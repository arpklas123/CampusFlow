package campusflow.io;

import campusflow.model.CampusLayout;
import campusflow.model.Link;
import campusflow.model.Schedule;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/** 프로젝트 MySQL의 여섯 기본 테이블을 한 읽기 전용 트랜잭션으로 읽는다. */
public final class MySqlDataLoader {
    private enum Table {
        BUILDINGS("buildings", "building_id, name, kind, x, y", "building_id"),
        FLOORS("floors", "floor_id, building_id, floor_label, capacity, room_count", "floor_id"),
        ROOMS("rooms", "floor_id, room, capacity", "floor_id, room"),
        LINKS("links", "link_type, from_floor_id, to_floor_id, distance_m, capacity, link_id", "link_id"),
        STUDENTS("students", "student_id, name, major, grade, start_floor_id, speed_mps", "student_id"),
        TIMETABLE("timetable", "student_id, day, start_minute, end_minute, floor_id, room, subject, timetable_id",
                "timetable_id");

        final String name;
        final String select;

        Table(String name, String columns, String order) {
            this.name = name;
            this.select = "SELECT " + columns + " FROM " + name + " ORDER BY " + order;
        }
    }

    public record Snapshot(DataLoader.CampusData campusData, String version,
                           Map<Link, String> linkIds, Map<String, Integer> rowCounts) {
        public Snapshot {
            linkIds = Map.copyOf(linkIds);
            rowCounts = Collections.unmodifiableMap(new LinkedHashMap<String, Integer>(rowCounts));
        }
    }

    public Snapshot load(Path envFile, File layoutDirectory) throws IOException {
        Map<String, String> settings = settings(envFile);
        String host = required(settings, "DB_HOST");
        String database = required(settings, "DB_NAME");
        String port = settings.getOrDefault("DB_PORT", "3306");
        if (!host.matches("[A-Za-z0-9][A-Za-z0-9.-]*") || !database.matches("[A-Za-z0-9_]+")
                || !port.matches("[0-9]{1,5}") || Integer.parseInt(port) < 1 || Integer.parseInt(port) > 65535) {
            throw new IOException("DB_HOST, DB_PORT, DB_NAME 형식을 확인하세요.");
        }

        Properties properties = new Properties();
        properties.setProperty("user", required(settings, "DB_USER"));
        properties.setProperty("password", required(settings, "DB_PASSWORD"));
        properties.setProperty("sslMode", "REQUIRED");
        properties.setProperty("connectTimeout", "8000");
        properties.setProperty("socketTimeout", "30000");
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException missing) {
            throw new IOException("MySQL JDBC 드라이버를 찾을 수 없습니다. MYSQL_JDBC_JAR 경로를 확인하세요.");
        }

        String url = "jdbc:mysql://" + host + ":" + port + "/" + database;
        try (Connection connection = DriverManager.getConnection(url, properties)) {
            connection.setReadOnly(true);
            connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            connection.setAutoCommit(false);
            try {
                return readSnapshot(connection, layoutDirectory);
            } finally {
                connection.rollback();
            }
        } catch (SQLException failure) {
            throw databaseError("MySQL 읽기 연결", failure);
        }
    }

    private Snapshot readSnapshot(Connection connection, File layoutDirectory) throws IOException {
        MessageDigest digest = sha256();
        Map<String, List<DataLoader.Row>> tables = new HashMap<String, List<DataLoader.Row>>();
        Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
        for (Table table : Table.values()) {
            hash(digest, table.name);
            List<DataLoader.Row> rows = readTable(connection, table, digest);
            tables.put(table.name, rows);
            counts.put(table.name, Integer.valueOf(rows.size()));
        }
        Map<Link, String> linkIds = new HashMap<Link, String>();
        DataLoader.CampusData data;
        try {
            data = new DataLoader().loadModel(new DataLoader.Rows() {
                @Override
                public List<DataLoader.Row> read(String table) { return tables.get(table); }
            }, layoutDirectory, linkIds);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("MySQL 기본 데이터의 형식 또는 모델 참조가 올바르지 않습니다.");
        }
        validateReferences(data, tables, linkIds);
        return new Snapshot(data, HexFormat.of().formatHex(digest.digest()), linkIds, counts);
    }

    private List<DataLoader.Row> readTable(Connection connection, Table table, MessageDigest digest) throws IOException {
        List<DataLoader.Row> rows = new ArrayList<DataLoader.Row>();
        try (Statement statement = connection.createStatement()) {
            statement.setQueryTimeout(30);
            try (ResultSet result = statement.executeQuery(table.select)) {
                int columns = result.getMetaData().getColumnCount();
                while (result.next()) {
                    String[] values = new String[columns];
                    for (int column = 0; column < columns; column++) {
                        values[column] = result.getString(column + 1);
                        if (values[column] == null) throw new IOException("MySQL " + table.name + "에 NULL 값이 있습니다.");
                        hash(digest, values[column]);
                    }
                    if (table == Table.TIMETABLE) {
                        int start = result.getInt("start_minute");
                        int end = result.getInt("end_minute");
                        if (start < 0 || start >= end || end > 1440) {
                            throw new IOException("MySQL timetable에 잘못된 수업 시각이 있습니다.");
                        }
                        values[2] = Schedule.formatTime(start);
                        values[3] = Schedule.formatTime(end);
                    }
                    rows.add(new DataLoader.Row(table.name, rows.size() + 1, values));
                }
            }
        } catch (SQLException failure) {
            throw databaseError("MySQL " + table.name + " 조회", failure);
        }
        hash(digest, Integer.toString(rows.size()));
        return rows;
    }

    private void validateReferences(DataLoader.CampusData data, Map<String, List<DataLoader.Row>> rows,
                                    Map<Link, String> linkIds) throws IOException {
        if (data.getCampus().getBuildings().isEmpty() || data.getStudents().isEmpty() || rows.get("timetable").isEmpty()) {
            throw new IOException("MySQL의 건물·학생·시간표 기본 데이터가 비어 있습니다.");
        }
        Map<String, Set<String>> rooms = new HashMap<String, Set<String>>();
        for (DataLoader.Row row : rows.get("rooms")) {
            String floor = row.text(0);
            if (data.getCampus().getFloor(floor) == null) {
                throw new IOException("MySQL rooms가 등록되지 않은 층을 참조합니다.");
            }
            Set<String> names = rooms.get(floor);
            if (names == null) {
                names = new HashSet<String>();
                rooms.put(floor, names);
            }
            if (!names.add(row.text(1))) throw new IOException("MySQL rooms에 중복 강의실이 있습니다.");
        }
        for (DataLoader.Row row : rows.get("timetable")) {
            Set<String> names = rooms.get(row.text(4));
            if (names == null || !names.contains(row.text(5))) {
                throw new IOException("MySQL timetable이 등록되지 않은 강의실을 참조합니다.");
            }
        }
        if (new HashSet<String>(linkIds.values()).size() != linkIds.size()) {
            throw new IOException("MySQL links에 중복 간선 ID가 있습니다.");
        }
        if (data.getLayout().getPlaces().isEmpty()) throw new IOException("MySQL 데이터와 대조할 지도 CSV가 필요합니다.");
        for (CampusLayout.Place place : data.getLayout().getPlaces()) {
            String name = place.getBuildingName();
            if (data.getCampus().getBuilding(name.isEmpty() ? place.getName() : name) == null) {
                throw new IOException("지도 CSV에 MySQL 기본 데이터와 대응하지 않는 장소가 있습니다: " + place.getName());
            }
        }
    }

    /** 원본 내용은 출력하지 않고, 읽은 프로젝트 설정의 조합을 식별한다. */
    public static String settingsVersion(Path... files) throws IOException {
        MessageDigest digest = sha256();
        for (Path file : files) {
            hash(digest, file.getFileName().toString());
            if (Files.isRegularFile(file)) {
                byte[] content = Files.readAllBytes(file);
                digest.update(ByteBuffer.allocate(4).putInt(content.length).array());
                digest.update(content);
            } else {
                digest.update(ByteBuffer.allocate(4).putInt(-1).array());
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }

    private static void hash(MessageDigest digest, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        digest.update(ByteBuffer.allocate(4).putInt(bytes.length).array());
        digest.update(bytes);
    }

    private static Map<String, String> settings(Path file) throws IOException {
        if (!Files.isRegularFile(file)) throw new IOException("MySQL 접속 정보를 담은 루트 .env가 필요합니다.");
        Map<String, String> values = new HashMap<String, String>();
        for (String raw : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String line = raw.replaceFirst("^\\uFEFF", "").strip();
            int equals = line.indexOf('=');
            if (equals < 1 || line.startsWith("#")) continue;
            String name = line.substring(0, equals).strip();
            if (!Set.of("DB_HOST", "DB_PORT", "DB_NAME", "DB_USER", "DB_PASSWORD").contains(name)) continue;
            String value = line.substring(equals + 1).strip();
            if (value.length() >= 2 && (value.startsWith("'") && value.endsWith("'")
                    || value.startsWith("\"") && value.endsWith("\""))) {
                value = value.substring(1, value.length() - 1);
            }
            if (values.putIfAbsent(name, value) != null) throw new IOException("MySQL 설정 이름이 중복됩니다: " + name);
        }
        return values;
    }

    private static String required(Map<String, String> values, String name) throws IOException {
        String value = values.get(name);
        if (value == null || value.isBlank()) throw new IOException("MySQL 설정이 필요합니다: " + name);
        return value;
    }

    private static IOException databaseError(String operation, SQLException failure) {
        return new IOException(operation + " 실패 (SQLState " + failure.getSQLState()
                + ", 오류 코드 " + failure.getErrorCode() + ").");
    }
}
