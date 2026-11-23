package campusflow.pipeline;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** CSV 6종을 검증한 뒤 psql로 PostgreSQL에 전체 교체 적재한다. */
public final class CsvIngest {
    private static final String[] TABLES = {"buildings", "floors", "rooms", "links", "students", "timetable"};
    private static final String[][] HEADERS = {
        {"buildingId", "name", "kind", "x", "y"},
        {"floorId", "buildingId", "floor", "capacity", "roomCount"},
        {"floorId", "building", "room", "capacity"},
        {"type", "from", "to", "distance", "capacity"},
        {"studentId", "name", "major", "grade", "startFloorId", "speed"},
        {"studentId", "day", "startTime", "endTime", "floorId", "room", "subject"}
    };
    private static final String[] COLUMNS = {
        "building_id, name, kind, x, y",
        "floor_id, building_id, floor_label, capacity, room_count",
        "floor_id, room, capacity",
        "link_id, link_type, from_floor_id, to_floor_id, distance_m, capacity",
        "student_id, name, major, grade, start_floor_id, speed_mps",
        "timetable_id, student_id, day, start_minute, end_minute, floor_id, room, subject"
    };
    private static final String[] KINDS = {"LECTURE", "DORM", "FACILITY", "FIELD", "GATE", "STOP", "JUNCTION", "ENTRANCE"};
    private static final String[] DAYS = {"월", "화", "수", "목", "금", "토", "일"};

    private CsvIngest() { }

    static final class Data {
        final LinkedHashMap<String, List<Object[]>> rows = new LinkedHashMap<String, List<Object[]>>();

        Data() {
            for (String table : TABLES) {
                rows.put(table, new ArrayList<Object[]>());
            }
        }

        public int count(String table) {
            return rows.get(table).size();
        }
    }

    private static final class Period {
        final int start;
        final int end;
        final CsvReader.Record source;

        Period(int start, int end, CsvReader.Record source) {
            this.start = start;
            this.end = end;
            this.source = source;
        }
    }

    static Data validate(Path directory) throws IOException {
        List<List<CsvReader.Record>> files = new ArrayList<List<CsvReader.Record>>();
        for (int i = 0; i < TABLES.length; i++) {
            files.add(CsvReader.read(directory.resolve(TABLES[i] + ".csv"), HEADERS[i]));
        }
        Data data = new Data();
        Map<String, String> buildings = new HashMap<String, String>();
        Set<String> buildingNames = new HashSet<String>();
        for (CsvReader.Record row : files.get(0)) {
            String id = required(row, 0, "buildingId");
            String name = required(row, 1, "name");
            if (buildings.containsKey(id)) {
                throw row.error("buildingId", "파일 안에서 값이 중복됩니다.");
            }
            unique(row, "name", name, buildingNames);
            String kind = required(row, 2, "kind");
            if (!contains(KINDS, kind)) {
                throw row.error("kind", "알 수 없는 장소 종류입니다.");
            }
            buildings.put(id, name);
            data.rows.get("buildings").add(new Object[] {id, name, kind,
                    Integer.valueOf(integer(row, 3, "x", Integer.MIN_VALUE)),
                    Integer.valueOf(integer(row, 4, "y", Integer.MIN_VALUE))});
        }

        Map<String, String> floors = new HashMap<String, String>();
        Map<String, Integer> roomCounts = new HashMap<String, Integer>();
        Set<String> floorLabels = new HashSet<String>();
        for (CsvReader.Record row : files.get(1)) {
            String id = required(row, 0, "floorId");
            if (floors.containsKey(id)) {
                throw row.error("floorId", "파일 안에서 값이 중복됩니다.");
            }
            String building = required(row, 1, "buildingId");
            reference(row, "buildingId", building, buildings.keySet());
            String label = required(row, 2, "floor");
            unique(row, "floor", key(building, label), floorLabels);
            int capacity = integer(row, 3, "capacity", 0);
            int count = integer(row, 4, "roomCount", 0);
            floors.put(id, building);
            roomCounts.put(id, Integer.valueOf(count));
            data.rows.get("floors").add(new Object[] {id, building, label,
                    Integer.valueOf(capacity), Integer.valueOf(count)});
        }

        Set<String> rooms = new HashSet<String>();
        Map<String, Integer> actualRooms = new HashMap<String, Integer>();
        Map<String, Long> actualCapacity = new HashMap<String, Long>();
        for (CsvReader.Record row : files.get(2)) {
            String floor = required(row, 0, "floorId");
            reference(row, "floorId", floor, floors.keySet());
            String building = required(row, 1, "building");
            if (!building.equals(buildings.get(floors.get(floor)))) {
                throw row.error("building", "층이 속한 건물 이름과 다릅니다.");
            }
            String room = required(row, 2, "room");
            unique(row, "room", key(floor, room), rooms);
            int capacity = integer(row, 3, "capacity", 1);
            Integer previous = actualRooms.get(floor);
            actualRooms.put(floor, Integer.valueOf(previous == null ? 1 : previous.intValue() + 1));
            Long previousCapacity = actualCapacity.get(floor);
            actualCapacity.put(floor, Long.valueOf((previousCapacity == null ? 0L : previousCapacity.longValue())
                    + capacity));
            data.rows.get("rooms").add(new Object[] {floor, room, Integer.valueOf(capacity)});
        }
        for (CsvReader.Record row : files.get(1)) {
            String floor = row.values[0];
            Integer actual = actualRooms.get(floor);
            if (roomCounts.get(floor).intValue() != (actual == null ? 0 : actual.intValue())) {
                throw row.error("roomCount", "rooms.csv의 강의실 수와 다릅니다.");
            }
            Long sum = actualCapacity.get(floor);
            if (Integer.parseInt(row.values[3]) != (sum == null ? 0L : sum.longValue())) {
                throw row.error("capacity", "rooms.csv의 강의실 정원 합계와 다릅니다.");
            }
        }

        for (CsvReader.Record row : files.get(3)) {
            String type = required(row, 0, "type");
            if (!"STAIR".equals(type) && !"WALK".equals(type)) {
                throw row.error("type", "알 수 없는 간선 종류입니다.");
            }
            String from = required(row, 1, "from");
            String to = required(row, 2, "to");
            reference(row, "from", from, floors.keySet());
            reference(row, "to", to, floors.keySet());
            if (from.equals(to)) {
                throw row.error("from/to", "같은 층을 연결할 수 없습니다.");
            }
            data.rows.get("links").add(new Object[] {Integer.valueOf(row.number), type, from, to,
                    Double.valueOf(positive(row, 3, "distance")),
                    Integer.valueOf(integer(row, 4, "capacity", 0))});
        }

        Set<String> students = new HashSet<String>();
        for (CsvReader.Record row : files.get(4)) {
            String id = required(row, 0, "studentId");
            unique(row, "studentId", id, students);
            String start = required(row, 4, "startFloorId");
            reference(row, "startFloorId", start, floors.keySet());
            data.rows.get("students").add(new Object[] {id, required(row, 1, "name"),
                    required(row, 2, "major"), Integer.valueOf(integer(row, 3, "grade", 0)),
                    start, Double.valueOf(positive(row, 5, "speed"))});
        }

        Map<String, List<Period>> periods = new HashMap<String, List<Period>>();
        for (CsvReader.Record row : files.get(5)) {
            String student = required(row, 0, "studentId");
            reference(row, "studentId", student, students);
            String day = required(row, 1, "day");
            if (!contains(DAYS, day)) {
                throw row.error("day", "알 수 없는 요일입니다.");
            }
            int start = minute(row, 2, "startTime", false);
            int end = minute(row, 3, "endTime", true);
            if (start >= end) {
                throw row.error("startTime/endTime", "종료가 시작보다 늦어야 합니다.");
            }
            String floor = required(row, 4, "floorId");
            String room = required(row, 5, "room");
            reference(row, "floorId/room", key(floor, room), rooms);
            String group = key(student, day);
            List<Period> schedule = periods.get(group);
            if (schedule == null) {
                schedule = new ArrayList<Period>();
                periods.put(group, schedule);
            }
            schedule.add(new Period(start, end, row));
            data.rows.get("timetable").add(new Object[] {Integer.valueOf(row.number), student,
                    day, Integer.valueOf(start), Integer.valueOf(end), floor, room,
                    required(row, 6, "subject")});
        }
        for (List<Period> schedule : periods.values()) {
            Collections.sort(schedule, new Comparator<Period>() {
                public int compare(Period left, Period right) {
                    return Integer.compare(left.start, right.start);
                }
            });
            for (int i = 1; i < schedule.size(); i++) {
                if (schedule.get(i - 1).end > schedule.get(i).start) {
                    throw schedule.get(i).source.error("startTime/endTime",
                            "같은 학생의 수업 시간이 겹칩니다.");
                }
            }
        }
        return data;
    }

    private static String required(CsvReader.Record row, int index, String column) {
        String value = row.values[index];
        if (value.trim().length() == 0 || value.indexOf('\0') >= 0) {
            throw row.error(column, "값이 비었거나 NUL 문자가 있습니다.");
        }
        return value;
    }

    private static int integer(CsvReader.Record row, int index, String column, int minimum) {
        String value = required(row, index, column);
        if (!value.matches("[+-]?[0-9]+")) {
            throw row.error(column, "정수가 아닙니다.");
        }
        try {
            int result = Integer.parseInt(value);
            if (result < minimum) {
                throw row.error(column, minimum + " 이상이어야 합니다.");
            }
            return result;
        } catch (NumberFormatException error) {
            throw row.error(column, "정수 범위를 벗어났습니다.");
        }
    }

    private static double positive(CsvReader.Record row, int index, String column) {
        String value = required(row, index, column);
        if (!value.matches("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?")) {
            throw row.error(column, "숫자가 아닙니다.");
        }
        try {
            double result = Double.parseDouble(value);
            if (!Double.isFinite(result) || result <= 0) {
                throw row.error(column, "0보다 큰 유한한 숫자여야 합니다.");
            }
            return result;
        } catch (NumberFormatException error) {
            throw row.error(column, "숫자가 아닙니다.");
        }
    }

    private static int minute(CsvReader.Record row, int index, String column, boolean endTime) {
        String value = required(row, index, column);
        if (!value.matches("[0-9]{2}:[0-9]{2}")) {
            throw row.error(column, "HH:MM 형식이어야 합니다.");
        }
        int hour = Integer.parseInt(value.substring(0, 2));
        int minute = Integer.parseInt(value.substring(3));
        if (minute > 59 || (hour > 23 && !(endTime && hour == 24 && minute == 0))) {
            throw row.error(column, "유효한 시각이 아닙니다.");
        }
        return hour * 60 + minute;
    }

    private static boolean contains(String[] values, String value) {
        for (String candidate : values) {
            if (candidate.equals(value)) {
                return true;
            }
        }
        return false;
    }

    private static String key(String first, String second) {
        return first.length() + ":" + first + second;
    }

    private static void unique(CsvReader.Record row, String column, String value, Set<String> seen) {
        if (!seen.add(value)) {
            throw row.error(column, "파일 안에서 값이 중복됩니다.");
        }
    }

    private static void reference(CsvReader.Record row, String column, String value, Set<String> known) {
        if (!known.contains(value)) {
            throw row.error(column, "참조하는 값이 없습니다.");
        }
    }

    static void writeSql(Data data, Writer writer, Path schema) throws IOException {
        writer.write("SET standard_conforming_strings = on;\nBEGIN;\n");
        writer.write(Files.readString(schema, StandardCharsets.UTF_8));
        writer.write('\n');
        for (int i = TABLES.length - 1; i >= 0; i--) {
            writer.write("DELETE FROM " + TABLES[i] + ";\n");
        }
        for (int i = 0; i < TABLES.length; i++) {
            for (Object[] row : data.rows.get(TABLES[i])) {
                writer.write("INSERT INTO " + TABLES[i] + " (" + COLUMNS[i] + ") VALUES (");
                for (int j = 0; j < row.length; j++) {
                    if (j > 0) {
                        writer.write(", ");
                    }
                    if (row[j] instanceof String) {
                        writer.write('\'');
                        writer.write(((String) row[j]).replace("'", "''"));
                        writer.write('\'');
                    } else {
                        writer.write(row[j].toString());
                    }
                }
                writer.write(");\n");
            }
        }
        writer.write("COMMIT;\n");
    }

    private static void load(Data data, String psql, Path schema) throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(psql, "-X", "-q", "-w", "-v", "ON_ERROR_STOP=1");
        builder.environment().put("PGCLIENTENCODING", "UTF8");
        builder.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        Path errors = Files.createTempFile("campusflow-psql-", ".log");
        try {
            builder.redirectError(errors.toFile());
            Process process = builder.start();
            IOException writeFailure = null;
            try (Writer writer = new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8)) {
                writeSql(data, writer, schema);
            } catch (IOException error) {
                writeFailure = error;
            }
            int exit = process.waitFor();
            if (exit != 0) {
                String detail = Files.readString(errors, StandardCharsets.UTF_8).trim();
                throw new IOException("PostgreSQL 적재 실패 (psql " + exit + "): " + detail);
            }
            if (writeFailure != null) {
                throw writeFailure;
            }
        } finally {
            Files.deleteIfExists(errors);
        }
    }

    public static void main(String[] args) {
        Path dataPath = Paths.get("data", "generated");
        Path schema = Paths.get("pipeline", "csv_ingest", "schema_postgres.sql");
        String psql = "psql";
        boolean check = false;
        for (int i = 0; i < args.length; i++) {
            if ("--check".equals(args[i])) {
                check = true;
            } else if ("--data".equals(args[i]) && i + 1 < args.length) {
                dataPath = Paths.get(args[++i]);
            } else if ("--psql".equals(args[i]) && i + 1 < args.length) {
                psql = args[++i];
            } else {
                System.err.println("사용법: CsvIngest [--check] [--data CSV_폴더] [--psql psql_경로]");
                System.exit(2);
            }
        }
        try {
            Data data = validate(dataPath);
            if (!check) {
                load(data, psql, schema);
            }
            System.out.println(check ? "CSV 검증 통과 (DB 변경 없음)" : "PostgreSQL 적재 완료");
            for (String table : TABLES) {
                System.out.println("  " + table + ": " + data.count(table) + "행");
            }
        } catch (IOException error) {
            System.err.println("적재 실패: " + error.getMessage());
            System.exit(1);
        } catch (IllegalArgumentException error) {
            System.err.println("적재 실패: " + error.getMessage());
            System.exit(1);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            System.err.println("적재 중단: " + error.getMessage());
            System.exit(1);
        }
    }
}
