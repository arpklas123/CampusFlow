package campusflow.io;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.Schedule;
import campusflow.model.Student;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class DataLoader {
    public static class CampusData {
        private final Campus campus;
        private final List<Student> students;

        public CampusData(Campus campus, List<Student> students) {
            this.campus = campus;
            this.students = students;
        }

        public Campus getCampus() {
            return campus;
        }

        public List<Student> getStudents() {
            return students;
        }
    }

    public CampusData load(File dataDirectory) throws IOException {
        Campus campus = new Campus();
        Map<String, Student> studentsById = new HashMap<String, Student>();

        loadBuildings(new File(dataDirectory, "buildings.csv"), campus);
        loadPaths(new File(dataDirectory, "paths.csv"), campus);
        List<Student> students = loadStudents(new File(dataDirectory, "students.csv"), campus, studentsById);
        loadTimeTable(new File(dataDirectory, "timetable.csv"), campus, studentsById);

        return new CampusData(campus, students);
    }

    private void loadBuildings(File file, Campus campus) throws IOException {
        List<String[]> rows = readCsv(file);
        for (String[] row : rows) {
            if (row.length < 5) continue;
            String id = row[0];
            String name = row[1];
            int capacity = Integer.parseInt(row[2]);
            int x = Integer.parseInt(row[3]);
            int y = Integer.parseInt(row[4]);
            campus.addBuilding(new Building(id, name, capacity, x, y));
        }
    }

    private void loadPaths(File file, Campus campus) throws IOException {
        List<String[]> rows = readCsv(file);
        for (String[] row : rows) {
            if (row.length < 4) continue;
            String from = row[0];
            String to = row[1];
            double distance = Double.parseDouble(row[2]);
            int capacity = Integer.parseInt(row[3]);
            campus.addPath(from, to, distance, capacity);
        }
    }

    private List<Student> loadStudents(File file, Campus campus, Map<String, Student> studentsById) throws IOException {
        List<Student> students = new ArrayList<Student>();
        List<String[]> rows = readCsv(file);
        for (String[] row : rows) {
            if (row.length < 5) continue;
            String id = row[0];
            String name = row[1];
            String major = row[2];
            Building startBuilding = campus.getBuilding(row[3]);
            double speed = Double.parseDouble(row[4]);
            if (startBuilding == null) {
                throw new IllegalArgumentException("학생 시작 건물이 존재하지 않습니다: " + row[3]);
            }
            Student student = new Student(id, name, major, startBuilding, speed);
            students.add(student);
            studentsById.put(id, student);
        }
        return students;
    }

    private void loadTimeTable(File file, Campus campus, Map<String, Student> studentsById) throws IOException {
        List<String[]> rows = readCsv(file);
        for (String[] row : rows) {
            if (row.length < 3) continue;
            Student student = studentsById.get(row[0]);
            if (student == null) continue;

            Schedule schedule;
            if (row.length >= 7) {
                String day = row[1];
                String destination = row[4];
                if (campus.getBuilding(destination) == null) {
                    throw new IllegalArgumentException("시간표 목적지 건물이 존재하지 않습니다: " + destination);
                }
                schedule = new Schedule(
                        day,
                        Schedule.parseTime(row[2]),
                        Schedule.parseTime(row[3]),
                        destination,
                        row[5],
                        row[6]
                );
            } else if (row.length >= 6) {
                String day = row[1];
                String destination = row[4];
                if (campus.getBuilding(destination) == null) {
                    throw new IllegalArgumentException("시간표 목적지 건물이 존재하지 않습니다: " + destination);
                }
                schedule = new Schedule(
                        day,
                        Schedule.parseTime(row[2]),
                        Schedule.parseTime(row[3]),
                        destination,
                        "",
                        row[5]
                );
            } else {
                if (campus.getBuilding(row[2]) == null) {
                    throw new IllegalArgumentException("시간표 목적지 건물이 존재하지 않습니다: " + row[2]);
                }
                schedule = new Schedule(Schedule.parseTime(row[1]), row[2]);
            }
            student.getTimeTable().addSchedule(schedule);
        }
    }

    private List<String[]> readCsv(File file) throws IOException {
        List<String[]> rows = new ArrayList<String[]>();
        BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8));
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

    private String[] splitCsvLine(String line) {
        List<String> tokens = new ArrayList<String>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                quoted = !quoted;
            } else if (ch == ',' && !quoted) {
                tokens.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        tokens.add(current.toString().trim());
        return tokens.toArray(new String[tokens.size()]);
    }
}
