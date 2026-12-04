package campusflow.io;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.CampusLayout;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.PlaceKind;
import campusflow.model.Schedule;
import campusflow.model.Student;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code data/generated} 의 CSV를 읽어 캠퍼스와 학생을 만든다.
 *
 * 이 CSV들은 {@code tools/extract.py} 가 xlsx 원본에서 뽑아 커밋해 둔 산출물이다.
 * 런타임은 CSV만 읽으므로 본체에 외부 의존성이 붙지 않는다.
 */
public class DataLoader {
    public static final String DEFAULT_DIRECTORY = "data/generated";

    /** 지도 배치 파일은 손으로 관리하므로 산출물 폴더가 아니라 data/ 에 있다. */
    public static final String LAYOUT_DIRECTORY = "data";

    public static class CampusData {
        private final Campus campus;
        private final List<Student> students;
        private final CampusLayout layout;

        public CampusData(Campus campus, List<Student> students, CampusLayout layout) {
            this.campus = campus;
            this.students = Collections.unmodifiableList(students);
            this.layout = layout;
        }

        public Campus getCampus() {
            return campus;
        }

        public List<Student> getStudents() {
            return students;
        }

        /** 지도 배치. 파일이 없으면 비어 있다 — 지도 화면만 못 그릴 뿐 시뮬레이션은 돌아간다. */
        public CampusLayout getLayout() {
            return layout;
        }
    }

    public CampusData load(File directory) throws IOException {
        return loadModel(new Rows() {
            @Override
            public List<Row> read(String table) throws IOException {
                return readCsv(new File(directory, table + ".csv"));
            }
        }, new File(LAYOUT_DIRECTORY), null);
    }

    interface Rows {
        List<Row> read(String table) throws IOException;
    }

    CampusData loadModel(Rows rows, File layoutDirectory, Map<Link, String> linkIds) throws IOException {
        Campus campus = new Campus();
        loadBuildings(rows.read("buildings"), campus);
        loadFloors(rows.read("floors"), campus);
        loadLinks(rows.read("links"), campus, linkIds, loadEntranceFloors(layoutDirectory, campus));

        Map<String, Student> studentsById = new HashMap<String, Student>();
        List<Student> students = loadStudents(rows.read("students"), campus, studentsById);
        loadTimeTable(rows.read("timetable"), campus, studentsById);

        for (Student student : students) {
            student.getTimeTable().sort();
        }
        return new CampusData(campus, students, loadLayout(layoutDirectory));
    }

    /**
     * 지도 배치를 읽는다.
     *
     * 없어도 시뮬레이션은 돌아가므로 예외를 던지지 않고 빈 배치를 돌려준다.
     */
    public CampusLayout loadLayout(File directory) throws IOException {
        CampusLayout layout = new CampusLayout();
        File places = new File(directory, "campus_places.csv");
        if (!places.exists()) {
            return layout;
        }
        List<Row> placeRows = readCsv(places);
        Map<String, PlaceKind> kinds = new HashMap<String, PlaceKind>();
        for (Row row : placeRows) {
            row.require(5, "name,kind,building,x,y");
            if (kinds.put(row.text(0), row.placeKind(1)) != null) {
                throw row.fail("지도 지점 이름이 중복됩니다: " + row.text(0));
            }
        }
        Map<String, String> displayNames = loadDormDisplayNames(directory, kinds);
        for (Row row : placeRows) {
            row.require(5, "name,kind,building,x,y");
            try {
                layout.addPlace(new CampusLayout.Place(row.text(0), row.placeKind(1),
                        row.text(2), row.integer(3, "x"), row.integer(4, "y"),
                        displayNames.get(row.text(0))));
            } catch (IllegalArgumentException invalid) {
                throw row.fail(invalid.getMessage());
            }
        }
        File walks = new File(directory, "campus_walks.csv");
        if (walks.exists()) {
            for (Row row : readCsv(walks)) {
                row.require(2, "from,to");
                if (row.values.length > 3) throw row.fail("형식은 from,to,via 입니다");
                List<CampusLayout.Position> bends = new ArrayList<CampusLayout.Position>();
                try {
                    if (row.values.length > 2 && !row.text(2).isEmpty()) {
                        for (String point : row.text(2).split(";", -1)) {
                            String[] xy = point.trim().split(":", -1);
                            if (xy.length != 2) {
                                throw new IllegalArgumentException("꺾임점 형식은 x:y;x:y 입니다");
                            }
                            bends.add(new CampusLayout.Position(
                                    Integer.parseInt(xy[0]), Integer.parseInt(xy[1])));
                        }
                    }
                    layout.addWalk(row.text(0), row.text(1), bends);
                } catch (IllegalArgumentException invalid) {
                    throw row.fail("보행로 형상 오류: " + invalid.getMessage());
                }
            }
        }
        return layout;
    }

    private Map<String, String> loadDormDisplayNames(File directory,
                                                    Map<String, PlaceKind> kinds) throws IOException {
        Map<String, String> names = new HashMap<String, String>();
        File file = new File(directory, "dorm_display_names.csv");
        if (!file.exists()) return names;
        for (Row row : readCsv(file, "place,display_name,source")) {
            row.require(3, "place,display_name,source");
            if (row.values.length != 3) throw row.fail("형식은 place,display_name,source 입니다");
            String place = row.text(0), label = row.text(1);
            if (kinds.get(place) != PlaceKind.DORM) {
                throw row.fail("등록된 생활관 장소가 아닙니다: " + place);
            }
            if (!label.matches("10[1-8]동")) throw row.fail("표시명은 101동~108동이어야 합니다: " + label);
            if (row.text(2).isEmpty()) throw row.fail("표시명 대응 근거가 비어 있습니다");
            if (names.containsKey(place)) throw row.fail("생활관 장소가 중복됩니다: " + place);
            if (names.containsValue(label)) throw row.fail("생활관 표시명이 중복됩니다: " + label);
            names.put(place, label);
        }
        return names;
    }

    /** buildingId,name,kind,x,y */
    private void loadBuildings(List<Row> rows, Campus campus) {
        for (Row row : rows) {
            row.require(5, "buildingId,name,kind,x,y");
            try {
                campus.addBuilding(new Building(row.text(0), row.text(1), row.placeKind(2),
                        row.integer(3, "x"), row.integer(4, "y")));
            } catch (IllegalArgumentException invalid) {
                throw row.fail(invalid.getMessage());
            }
        }
    }

    /** floorId,buildingId,floor,capacity,roomCount */
    private void loadFloors(List<Row> rows, Campus campus) {
        for (Row row : rows) {
            row.require(5, "floorId,buildingId,floor,capacity,roomCount");
            Building building = campus.getBuilding(row.text(1));
            if (building == null) {
                throw row.fail("층이 참조하는 건물이 없습니다: " + row.text(1));
            }
            try {
                campus.addFloor(new Floor(row.text(0), building, row.text(2),
                        row.integer(3, "capacity"), row.integer(4, "roomCount")));
            } catch (IllegalArgumentException invalid) {
                throw row.fail(invalid.getMessage());
            }
        }
    }

    /** 선택적 출입층 운영 설정. CSV/DB 공통 로딩에서 적용하고 생성된 모델은 이후 변경하지 않는다. */
    private Map<Building, Floor> loadEntranceFloors(File directory, Campus campus) throws IOException {
        Map<Building, Floor> entrances = new HashMap<Building, Floor>();
        File file = new File(directory, "campus_entrances.csv");
        if (!file.exists()) return entrances;
        Map<String, Boolean> seen = new HashMap<String, Boolean>();
        for (Row row : readCsv(file, "buildingId,floorId,source")) {
            row.require(3, "buildingId,floorId,source");
            if (row.values.length != 3 || row.text(2).isEmpty()) throw row.fail("출입층 3개 열과 근거가 필요합니다");
            if (seen.put(row.text(0), Boolean.TRUE) != null) throw row.fail("출입층 건물이 중복됩니다: " + row.text(0));
            Building building = campus.getBuilding(row.text(0));
            // 부분 데이터셋에 없는 건물의 전체 캠퍼스 설정은 적용하지 않는다.
            if (building == null) continue;
            Floor floor = campus.getFloor(row.text(1));
            if (!building.isLecture() || floor == null || floor.getBuilding() != building) {
                throw row.fail("출입층은 해당 강의동의 등록 층이어야 합니다: " + row.text(1));
            }
            entrances.put(building, floor);
        }
        return entrances;
    }

    /** type,from,to,distance,capacity */
    private void loadLinks(List<Row> rows, Campus campus, Map<Link, String> linkIds, Map<Building, Floor> entrances) {
        for (Row row : rows) {
            row.require(5, "type,from,to,distance,capacity");
            Floor from = campus.getFloor(row.text(1));
            Floor to = campus.getFloor(row.text(2));
            if (from == null || to == null) {
                throw row.fail("간선이 참조하는 층이 없습니다: "
                        + row.text(1) + " - " + row.text(2));
            }
            if (row.linkType(0) == LinkType.ELEVATOR) {
                throw row.fail("엘리베이터는 호기·정차 층·시간을 elevator_scenario.csv에 지정해야 합니다.");
            }
            if (row.linkType(0) == LinkType.WALK && from.getBuilding() != to.getBuilding()) {
                Floor entrance = entrances.get(from.getBuilding());
                if (entrance != null) from = entrance;
                entrance = entrances.get(to.getBuilding());
                if (entrance != null) to = entrance;
            }
            Link link = new Link(row.linkType(0), from, to,
                    row.decimal(3, "distance"), row.integer(4, "capacity"));
            campus.addLink(link);
            if (linkIds != null) linkIds.put(link, row.text(5));
        }
    }

    /** studentId,name,major,grade,startFloorId,speed */
    private List<Student> loadStudents(List<Row> rows, Campus campus, Map<String, Student> studentsById) {
        List<Student> students = new ArrayList<Student>();
        for (Row row : rows) {
            row.require(6, "studentId,name,major,grade,startFloorId,speed");
            Floor start = campus.getFloor(row.text(4));
            if (start == null) {
                throw row.fail("학생 출발 층이 없습니다: " + row.text(4));
            }
            Student student = new Student(row.text(0), row.text(1), row.text(2),
                    row.integer(3, "grade"), start, row.decimal(5, "speed"));
            students.add(student);
            studentsById.put(student.getStudentId(), student);
        }
        return students;
    }

    /** studentId,day,startTime,endTime,floorId,room,subject */
    private void loadTimeTable(List<Row> rows, Campus campus, Map<String, Student> studentsById) {
        for (Row row : rows) {
            row.require(7, "studentId,day,startTime,endTime,floorId,room,subject");
            Student student = studentsById.get(row.text(0));
            if (student == null) {
                throw row.fail("시간표가 참조하는 학생이 없습니다: " + row.text(0));
            }

            Floor floor = campus.getFloor(row.text(4));
            if (floor == null) {
                throw row.fail("시간표가 참조하는 층이 없습니다: " + row.text(4));
            }
            student.getTimeTable().add(new Schedule(row.text(1),
                    Schedule.parseTime(row.text(2)), Schedule.parseTime(row.text(3)),
                    floor, row.text(5), row.text(6)));
        }
    }

    private List<Row> readCsv(File file) throws IOException {
        return readCsv(file, null);
    }

    private List<Row> readCsv(File file, String expectedHeader) throws IOException {
        if (!file.exists()) {
            throw new IOException("데이터 파일을 찾을 수 없습니다: " + file.getPath());
        }
        List<Row> rows = new ArrayList<Row>();
        BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8));
        try {
            String line;
            int lineNumber = 0;
            boolean first = true;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                line = line.trim();
                if (lineNumber == 1 && line.startsWith("\uFEFF")) line = line.substring(1).trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                if (first) {
                    if (expectedHeader != null && !expectedHeader.equals(line)) {
                        throw new Row(file.getName(), lineNumber, new String[0]).fail(
                                "헤더는 " + expectedHeader + " 이어야 합니다");
                    }
                    first = false;
                    continue;
                }
                rows.add(new Row(file.getName(), lineNumber, splitCsvLine(line)));
            }
            if (first && expectedHeader != null) {
                throw new Row(file.getName(), Math.max(1, lineNumber), new String[0]).fail("헤더가 없습니다");
            }
        } finally {
            reader.close();
        }
        return rows;
    }

    /**
     * CSV 한 행. 파일명과 줄 번호를 함께 들고 다닌다.
     *
     * 예전에는 칸이 모자란 행을 {@code continue} 로 조용히 버렸다. links.csv 의 한
     * 행이 손상되면 간선이 하나 사라진 그래프로 시뮬레이션이 그대로 돌았다
     * (docs/DEFECTS.md 결함 3). 이제 어디가 잘못됐는지 한글로 짚고 멈춘다.
     */
    static class Row {
        private final String fileName;
        private final int lineNumber;
        private final String[] values;

        Row(String fileName, int lineNumber, String[] values) {
            this.fileName = fileName;
            this.lineNumber = lineNumber;
            this.values = values;
        }

        /** 칸 수가 모자라면 어디가 몇 칸인지 짚고 멈춘다. */
        private void require(int columns, String format) {
            if (values.length < columns) {
                throw fail("칸이 모자랍니다 — " + columns + "칸이어야 하는데 "
                        + values.length + "칸입니다. 형식: " + format);
            }
        }

        String text(int index) {
            return values[index];
        }

        private int integer(int index, String column) {
            String trimmed = values[index].trim();
            if (trimmed.isEmpty()) return 0;
            try {
                return Integer.parseInt(trimmed);
            } catch (NumberFormatException notANumber) {
                throw fail(column + " 가 정수가 아닙니다: \"" + values[index] + "\"");
            }
        }

        private double decimal(int index, String column) {
            String trimmed = values[index].trim();
            if (trimmed.isEmpty()) return 0.0;
            try {
                return Double.parseDouble(trimmed);
            } catch (NumberFormatException notANumber) {
                throw fail(column + " 가 숫자가 아닙니다: \"" + values[index] + "\"");
            }
        }

        private PlaceKind placeKind(int index) {
            try {
                return PlaceKind.valueOf(values[index].trim());
            } catch (IllegalArgumentException unknown) {
                throw fail("알 수 없는 장소 종류입니다: \"" + values[index] + "\"");
            }
        }

        private LinkType linkType(int index) {
            try {
                return LinkType.valueOf(values[index].trim());
            } catch (IllegalArgumentException unknown) {
                throw fail("알 수 없는 간선 종류입니다: \"" + values[index] + "\"");
            }
        }

        /** 파일명과 줄 번호를 붙인 예외. */
        IllegalArgumentException fail(String message) {
            return new IllegalArgumentException(
                    fileName + " " + lineNumber + "행: " + message);
        }
    }

    /**
     * CSV 한 줄을 칸으로 나눈다. 인용부호 안의 쉼표는 구분자로 보지 않는다.
     *
     * 상태를 쓰지 않는 순수 함수라 {@code static} 이다. 회귀 테스트에서 직접 부른다.
     */
    public static String[] splitCsvLine(String line) {
        List<String> tokens = new ArrayList<String>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                // 인용부호 안의 "" 는 리터럴 " 한 개다. 접지 않으면 두 개가 서로
                // 상쇄되어 글자가 사라진다 (docs/DEFECTS.md 결함 2).
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else {
                    quoted = !quoted;
                }
            } else if (ch == ',' && !quoted) {
                tokens.add(trimUnquoted(current));
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        tokens.add(trimUnquoted(current));
        return tokens.toArray(new String[tokens.size()]);
    }

    /**
     * 칸 양끝 공백을 떼어낸다.
     *
     * 인용부호 안에 있던 공백까지 떼면 왕복이 깨지지만, 지금 데이터에 그런 값이
     * 없고 기존 동작(전체 trim)을 바꾸면 회귀 위험이 있어 그대로 둔다.
     * 값 안의 공백이 의미를 갖게 되면 인용 구간을 따로 추적해야 한다.
     */
    private static String trimUnquoted(StringBuilder value) {
        return value.toString().trim();
    }
}
