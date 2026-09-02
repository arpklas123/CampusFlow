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
        Campus campus = new Campus();
        loadBuildings(new File(directory, "buildings.csv"), campus);
        loadFloors(new File(directory, "floors.csv"), campus);
        loadLinks(new File(directory, "links.csv"), campus);

        Map<String, Student> studentsById = new HashMap<String, Student>();
        List<Student> students = loadStudents(new File(directory, "students.csv"), campus, studentsById);
        loadTimeTable(new File(directory, "timetable.csv"), campus, studentsById);

        for (Student student : students) {
            student.getTimeTable().sort();
        }
        return new CampusData(campus, students, loadLayout(new File(LAYOUT_DIRECTORY)));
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
        for (String[] row : readCsv(places)) {
            if (row.length < 5) continue;
            layout.addPlace(new CampusLayout.Place(row[0], PlaceKind.valueOf(row[1]),
                    row[2], parseInt(row[3]), parseInt(row[4])));
        }
        File walks = new File(directory, "campus_walks.csv");
        if (walks.exists()) {
            for (String[] row : readCsv(walks)) {
                if (row.length < 2) continue;
                layout.addWalk(row[0], row[1]);
            }
        }
        return layout;
    }

    /** buildingId,name,x,y */
    private void loadBuildings(File file, Campus campus) throws IOException {
        for (String[] row : readCsv(file)) {
            if (row.length < 5) continue;
            campus.addBuilding(new Building(row[0], row[1], parseKind(row[2]),
                    parseInt(row[3]), parseInt(row[4])));
        }
    }

    private PlaceKind parseKind(String text) {
        try {
            return PlaceKind.valueOf(text.trim());
        } catch (IllegalArgumentException unknown) {
            throw new IllegalArgumentException("알 수 없는 건물 종류입니다: " + text);
        }
    }

    /** floorId,buildingId,floor,capacity,roomCount */
    private void loadFloors(File file, Campus campus) throws IOException {
        for (String[] row : readCsv(file)) {
            if (row.length < 5) continue;
            Building building = campus.getBuilding(row[1]);
            if (building == null) {
                throw new IllegalArgumentException("층이 참조하는 건물이 없습니다: " + row[1]);
            }
            campus.addFloor(new Floor(row[0], building, row[2], parseInt(row[3]), parseInt(row[4])));
        }
    }

    /** type,from,to,distance,capacity */
    private void loadLinks(File file, Campus campus) throws IOException {
        for (String[] row : readCsv(file)) {
            if (row.length < 5) continue;
            Floor from = campus.getFloor(row[1]);
            Floor to = campus.getFloor(row[2]);
            if (from == null || to == null) {
                throw new IllegalArgumentException("간선이 참조하는 층이 없습니다: " + row[1] + " - " + row[2]);
            }
            campus.addLink(new Link(LinkType.valueOf(row[0]), from, to,
                    Double.parseDouble(row[3]), parseInt(row[4])));
        }
    }

    /** studentId,name,major,grade,startFloorId,speed */
    private List<Student> loadStudents(File file, Campus campus,
                                       Map<String, Student> studentsById) throws IOException {
        List<Student> students = new ArrayList<Student>();
        for (String[] row : readCsv(file)) {
            if (row.length < 6) continue;
            Floor start = campus.getFloor(row[4]);
            if (start == null) {
                throw new IllegalArgumentException("학생 출발 층이 없습니다: " + row[4]);
            }
            Student student = new Student(row[0], row[1], row[2], parseInt(row[3]),
                    start, Double.parseDouble(row[5]));
            students.add(student);
            studentsById.put(student.getStudentId(), student);
        }
        return students;
    }

    /** studentId,day,startTime,endTime,floorId,room,subject */
    private void loadTimeTable(File file, Campus campus,
                               Map<String, Student> studentsById) throws IOException {
        for (String[] row : readCsv(file)) {
            if (row.length < 7) continue;
            Student student = studentsById.get(row[0]);
            if (student == null) continue;

            Floor floor = campus.getFloor(row[4]);
            if (floor == null) {
                throw new IllegalArgumentException("시간표가 참조하는 층이 없습니다: " + row[4]);
            }
            student.getTimeTable().add(new Schedule(row[1],
                    Schedule.parseTime(row[2]), Schedule.parseTime(row[3]),
                    floor, row[5], row[6]));
        }
    }

    private int parseInt(String text) {
        String trimmed = text.trim();
        return trimmed.isEmpty() ? 0 : Integer.parseInt(trimmed);
    }

    private List<String[]> readCsv(File file) throws IOException {
        if (!file.exists()) {
            throw new IOException("데이터 파일을 찾을 수 없습니다: " + file.getPath());
        }
        List<String[]> rows = new ArrayList<String[]>();
        BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8));
        try {
            String line;
            boolean first = true;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                if (first) {
                    first = false;
                    continue;
                }
                rows.add(splitCsvLine(line));
            }
        } finally {
            reader.close();
        }
        return rows;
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
