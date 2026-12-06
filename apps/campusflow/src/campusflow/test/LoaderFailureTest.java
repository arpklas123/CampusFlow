package campusflow.test;

import campusflow.io.DataLoader;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;

/**
 * 망가진 데이터를 만났을 때 어떻게 되는가.
 *
 * {@link IntegrityTest} 의 javadoc 이 <i>"DataLoader 의 로딩 시 검증이 유일한
 * 방어선"</i> 이라고 써 놓고도 그 방어선을 검사하지 않았다 (docs/DEFECTS.md 결함 8).
 *
 * <p>예전에는 칸이 모자란 행을 {@code continue} 로 조용히 버렸다. links.csv 의 한
 * 행이 손상되면 <b>간선이 하나 사라진 그래프로 시뮬레이션이 그대로 돌았다</b>
 * (결함 3). 이제 파일명과 줄 번호를 짚고 멈추는지 본다.
 */
public class LoaderFailureTest implements TestSuite {
    public String getName() {
        return "로딩 실패 경로 (DataLoader)";
    }

    public void run(Assertions check) throws IOException {
        File directory = createTempDirectory();
        try {
            writeValid(directory);
            check.truth("정상 데이터는 로딩된다", loads(directory));
            checkEntranceSettings(check, directory);
            checkWalkLayout(check, directory);

            // 칸이 모자란 행 — 예전에는 조용히 버렸다
            writeValid(directory);
            write(directory, "links.csv",
                    "type,from,to,distance,capacity\n"
                            + "STAIR,가-1F,가-2F,20,40\n"
                            + "STAIR,가-2F,가-3F\n");
            expectFailure(check, directory, "칸이 모자란 행",
                    "links.csv", "3행", "칸이 모자랍니다");

            // 숫자 아닌 값
            writeValid(directory);
            write(directory, "floors.csv",
                    "floorId,buildingId,floor,capacity,roomCount\n"
                            + "가-1F,B01,1,100,2\n"
                            + "가-2F,B01,2,백명,2\n"
                            + "가-3F,B01,3,100,2\n");
            expectFailure(check, directory, "정원이 숫자가 아닌 행",
                    "floors.csv", "3행", "정수가 아닙니다");

            // 알 수 없는 종류
            writeValid(directory);
            write(directory, "buildings.csv",
                    "buildingId,name,kind,x,y\n"
                            + "B01,가,강의동,10,10\n");
            expectFailure(check, directory, "알 수 없는 장소 종류",
                    "buildings.csv", "2행", "알 수 없는 장소 종류");

            // 없는 층을 가리키는 간선
            writeValid(directory);
            write(directory, "links.csv",
                    "type,from,to,distance,capacity\n"
                            + "STAIR,가-1F,가-9F,20,40\n");
            expectFailure(check, directory, "없는 층을 가리키는 간선",
                    "links.csv", "2행", "참조하는 층이 없습니다");

            // 없는 학생을 가리키는 시간표 — 예전에는 조용히 버렸다
            writeValid(directory);
            write(directory, "timetable.csv",
                    "studentId,day,startTime,endTime,floorId,room,subject\n"
                            + "없는학생,월,09:30,10:20,가-1F,101,테스트\n");
            expectFailure(check, directory, "없는 학생을 가리키는 시간표",
                    "timetable.csv", "2행", "참조하는 학생이 없습니다");

            // 파일이 아예 없을 때
            writeValid(directory);
            write(directory, "buildings.csv", "buildingId,name,kind,x,y\n"
                    + "B01,가,LECTURE,10,10\nB01,나,LECTURE,20,20\n");
            expectFailure(check, directory, "건물 ID 중복", "buildings.csv", "3행", "식별자가 중복");

            writeValid(directory);
            write(directory, "floors.csv", "floorId,buildingId,floor,capacity,roomCount\n"
                    + "가-1F,B01,lobby,100,2\n");
            expectFailure(check, directory, "층 표기 오류", "floors.csv", "2행", "층 표기가 올바르지");

            writeValid(directory);
            new File(directory, "students.csv").delete();
            try {
                new DataLoader().load(directory);
                check.fail("파일이 없는데 예외가 나지 않았다");
            } catch (IOException expected) {
                check.truth("파일 없음 메시지에 경로가 있다: " + expected.getMessage(),
                        expected.getMessage() != null
                                && expected.getMessage().contains("students.csv"));
            } catch (RuntimeException other) {
                check.fail("파일 없음에 IOException 이 아닌 " + other.getClass().getSimpleName());
            }
        } finally {
            deleteRecursively(directory);
        }
    }

    private void checkWalkLayout(Assertions check, File directory) throws IOException {
        write(directory, "campus_places.csv", "name,kind,building,x,y\n"
                + "가,JUNCTION,,0,0\n나,ENTRANCE,,20,20\n");
        write(directory, "campus_walks.csv", "from,to,via\n가,나,0:20\n");
        check.same("꺾임점 포함 지도 로딩", 3,
                new DataLoader().loadLayout(directory).getWalks().get(0).getPoints().size());
        String[] invalid = {"가,나,0:x", "가,나,1:2:3", "가,나,0:20;", "가,다,", "가,가,"};
        for (String row : invalid) {
            write(directory, "campus_walks.csv", "from,to,via\n" + row + "\n");
            try {
                new DataLoader().loadLayout(directory);
                check.fail("손상된 보행로가 로딩됨: " + row);
            } catch (IllegalArgumentException expected) {
                check.truth("보행로 오류에 파일명과 행 포함",
                        expected.getMessage().contains("campus_walks.csv 2행"));
            }
        }
        write(directory, "campus_walks.csv", "from,to,via\n가,나,\n나,가,\n");
        try {
            new DataLoader().loadLayout(directory);
            check.fail("역방향 중복 보행로가 로딩됨");
        } catch (IllegalArgumentException expected) {
            check.truth("중복 보행로에 행 번호 포함", expected.getMessage().contains("3행"));
        }
    }

    private void expectFailure(Assertions check, File directory, String label,
                               String fileName, String line, String reason) {
        try {
            new DataLoader().load(directory);
            check.fail(label + " — 예외가 나지 않고 그냥 로딩됐다");
        } catch (Exception thrown) {
            String message = thrown.getMessage() == null ? "" : thrown.getMessage();
            check.truth(label + " — 파일명이 있다 (" + message + ")",
                    message.contains(fileName));
            check.truth(label + " — 줄 번호가 있다 (" + message + ")",
                    message.contains(line));
            check.truth(label + " — 이유가 있다 (" + message + ")",
                    message.contains(reason));
        }
    }

    private void checkEntranceSettings(Assertions check, File directory) throws IOException {
        campusflow.model.Campus campus=new DataLoader().load(directory).getCampus();
        String header="buildingId,floorId,source\n";
        try {
            java.lang.reflect.Method method=DataLoader.class.getDeclaredMethod("loadEntranceFloors",File.class,campusflow.model.Campus.class);
            method.setAccessible(true);
            write(directory,"campus_entrances.csv",header+"B01,가-2F,합성 입력\n");
            java.util.Map<?,?> entries=(java.util.Map<?,?>)method.invoke(new DataLoader(),directory,campus);
            check.truth("출입층 설정은 등록 층 객체 사용",entries.get(campus.getBuilding("B01"))==campus.getFloor("가-2F"));
            for(String row:new String[]{"B01,가-9F,fixture\n","B01,가-2F,\n","B01,가-2F,fixture\nB01,가-1F,fixture\n"}) {
                write(directory,"campus_entrances.csv",header+row);
                try {method.invoke(new DataLoader(),directory,campus);check.fail("잘못된 출입층 설정 허용");}
                catch(java.lang.reflect.InvocationTargetException expected) {
                    check.truth("출입층 입력 오류는 파일/행 진단",expected.getCause().getMessage().contains("campus_entrances.csv")&&expected.getCause().getMessage().contains("행"));
                }
            }
            java.nio.file.Files.delete(new File(directory,"campus_entrances.csv").toPath());
        }catch(ReflectiveOperationException failure){throw new IOException("출입층 검증 실패",failure);}
    }

    private boolean loads(File directory) {
        try {
            new DataLoader().load(directory);
            return true;
        } catch (Exception thrown) {
            return false;
        }
    }

    /** 최소한의 정상 데이터 한 벌. 건물 하나에 층 셋, 학생 하나. */
    private void writeValid(File directory) throws IOException {
        write(directory, "buildings.csv",
                "buildingId,name,kind,x,y\n"
                        + "B01,가,LECTURE,10,10\n");
        write(directory, "floors.csv",
                "floorId,buildingId,floor,capacity,roomCount\n"
                        + "가-1F,B01,1,100,2\n"
                        + "가-2F,B01,2,100,2\n"
                        + "가-3F,B01,3,100,2\n");
        write(directory, "links.csv",
                "type,from,to,distance,capacity\n"
                        + "STAIR,가-1F,가-2F,20,40\n"
                        + "STAIR,가-2F,가-3F,20,40\n");
        write(directory, "students.csv",
                "studentId,name,major,grade,startFloorId,speed\n"
                        + "S001,S001,테스트학과,1,가-1F,1.3\n");
        write(directory, "timetable.csv",
                "studentId,day,startTime,endTime,floorId,room,subject\n"
                        + "S001,월,09:30,10:20,가-3F,301,테스트강의\n");
    }

    private void write(File directory, String name, String content) throws IOException {
        Writer writer = new OutputStreamWriter(
                new FileOutputStream(new File(directory, name)), StandardCharsets.UTF_8);
        try {
            writer.write(content);
        } finally {
            writer.close();
        }
    }

    private File createTempDirectory() throws IOException {
        File base = new File(System.getProperty("java.io.tmpdir"),
                "campusflow-loader-" + System.nanoTime());
        if (!base.mkdirs()) {
            throw new IOException("임시 폴더를 만들 수 없습니다: " + base.getPath());
        }
        return base;
    }

    private void deleteRecursively(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        file.delete();
    }
}
