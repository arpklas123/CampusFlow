package campusflow.pipeline;

import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class CsvIngestTest {
    private CsvIngestTest() { }

    private static void write(Path folder, String name, String text) throws Exception {
        Files.writeString(folder.resolve(name + ".csv"), text, StandardCharsets.UTF_8);
    }

    private static void sample(Path folder) throws Exception {
        write(folder, "buildings", "buildingId,name,kind,x,y\nB1,본관,LECTURE,10,20\n");
        write(folder, "floors", "floorId,buildingId,floor,capacity,roomCount\nB1-1F,B1,1,30,1\n");
        write(folder, "rooms", "floorId,building,room,capacity\nB1-1F,본관,101,30\n");
        write(folder, "links", "type,from,to,distance,capacity\n");
        write(folder, "students", "studentId,name,major,grade,startFloorId,speed\n"
                + "S1,가상 학생,시험,1,B1-1F,1.3\n");
        write(folder, "timetable", "studentId,day,startTime,endTime,floorId,room,subject\n"
                + "S1,월,09:30,10:20,B1-1F,101,\"O'Brien, 자료\n실습\"\n");
    }

    private static void check(boolean value, String message) {
        if (!value) {
            throw new AssertionError(message);
        }
    }

    public static void main(String[] args) throws Exception {
        Path folder = Files.createTempDirectory("campusflow-csv-test-");
        try {
            sample(folder);
            CsvIngest.Data data = CsvIngest.validate(folder);
            write(folder, "buildings", "buildingId,name,kind,x,y\nB1,본관,LECTURE,10,20\n"
                    + "J1,합류점,JUNCTION,1,2\nE1,진입점,ENTRANCE,3,4\n");
            check(CsvIngest.validate(folder).count("buildings") == 3, "실외 합류·진입 노드 허용");
            sample(folder);
            check(data.count("timetable") == 1, "시간표 행 수");
            StringWriter sql = new StringWriter();
            CsvIngest.writeSql(data, sql, Path.of("pipeline", "csv_ingest", "schema_postgres.sql"));
            check(sql.toString().contains("O''Brien, 자료\n실습"), "SQL 인용");
            check(sql.toString().endsWith("COMMIT;\n"), "트랜잭션 종료");

            write(folder, "timetable", "studentId,day,startTime,endTime,floorId,room,subject\n"
                    + "S1,월,23:00,24:00,B1-1F,101,야간 수업\n");
            CsvIngest.Data midnight = CsvIngest.validate(folder);
            StringWriter midnightSql = new StringWriter();
            CsvIngest.writeSql(midnight, midnightSql,
                    Path.of("pipeline", "csv_ingest", "schema_postgres.sql"));
            check(midnightSql.toString().contains("'월', 1380, 1440"), "24:00 종료 허용");
            write(folder, "timetable", "studentId,day,startTime,endTime,floorId,room,subject\n"
                    + "S1,월,24:00,24:00,B1-1F,101,오류\n");
            try {
                CsvIngest.validate(folder);
                throw new AssertionError("24:00 시작을 놓쳤습니다.");
            } catch (IllegalArgumentException expected) {
                check(expected.getMessage().contains("startTime"), "시작 시각 오류 위치");
            }

            sample(folder);
            write(folder, "floors", "floorId,buildingId,floor,capacity,roomCount\nB1-1F,B1,1,999,1\n");
            try {
                CsvIngest.validate(folder);
                throw new AssertionError("층 정원 불일치를 놓쳤습니다.");
            } catch (IllegalArgumentException expected) {
                check(expected.getMessage().contains("floors.csv 2행"), "층 정원 오류 위치");
            }
            sample(folder);

            write(folder, "timetable", "studentId,day,startTime,endTime,floorId,room,subject\n"
                    + "S1,월,09:30,10:20,B1-1F,999,오류\n");
            try {
                CsvIngest.validate(folder);
                throw new AssertionError("참조 오류를 놓쳤습니다.");
            } catch (IllegalArgumentException expected) {
                check(expected.getMessage().contains("timetable.csv 2행"), "오류 위치");
            }

            Path bom = folder.resolve("bom.csv");
            Files.writeString(bom, "\ufeffid,text\r\n1,\"쉼표, 따옴표 \"\"와\"\"\r\n줄바꿈\"\r\n",
                    StandardCharsets.UTF_8);
            check(CsvReader.read(bom, new String[] {"id", "text"}).get(0).values[1]
                    .equals("쉼표, 따옴표 \"와\"\n줄바꿈"), "BOM과 여러 줄 CSV");
            System.out.println("CSV Java 파이프라인 테스트 통과");
        } finally {
            for (String name : new String[] {"buildings.csv", "floors.csv", "rooms.csv",
                    "links.csv", "students.csv", "timetable.csv", "bom.csv"}) {
                Files.deleteIfExists(folder.resolve(name));
            }
            Files.delete(folder);
        }
    }
}
