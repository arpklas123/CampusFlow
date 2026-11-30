package campusflow.test;

import campusflow.Main;
import campusflow.gui.CampusFlowFrame;
import campusflow.io.*;
import campusflow.model.*;
import campusflow.simulation.*;
import campusflow.simulation.query.*;
import java.awt.GraphicsEnvironment;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.*;
import javax.swing.*;

public final class ElevatorChatIntegrationTest implements TestSuite {
    public String getName() { return "챗봇·엘베 연결의 시각/요일·엔진 선택"; }
    public void run(final Assertions check) throws Exception {
        startupFactory(check);
        if (GraphicsEnvironment.isHeadless()) {
            System.out.println("         챗봇·엘베 통합 JFrame 검사 생략: 헤드리스"); return;
        }
        SwingUtilities.invokeAndWait(new Runnable() { public void run() {
            try { guiTime(check); } catch (Exception failure) { throw new RuntimeException(failure); }
        }});
    }
    private void startupFactory(Assertions check) throws Exception {
        Path directory = Files.createTempDirectory("campusflow-startup-");
        try {
            Files.writeString(directory.resolve("walk.csv"), "from,to,width_m,flow_per_m_s,source,window_minutes\n*,*,3,1,fixture,1\n", StandardCharsets.UTF_8);
            Files.writeString(directory.resolve("lift.csv"), ElevatorLoader.HEADER + "\nL,B,1;3,5,1,4,30,8,true,fixture\n", StandardCharsets.UTF_8);
            Files.writeString(directory.resolve("event.csv"), ElevatorEventLoader.HEADER + "\nL,G,B-1F,0,1,1,0,0,1,1,30,600,fixture\n", StandardCharsets.UTF_8);
            Files.writeString(directory.resolve("area.csv"), ElevatorAreaLoader.HEADER + "\nL,.4,.2,.8,fixture\n", StandardCharsets.UTF_8);
            for (boolean database : new boolean[] {false, true}) for (boolean events : new boolean[] {false, true}) {
                List<String> args = new ArrayList<String>();
                if (database) args.add("--db");
                if (events) args.add("--elevator-events");
                if (!database) args.add("unused-csv-directory");
                args.add(directory.resolve("walk.csv").toString()); args.add(directory.resolve("lift.csv").toString());
                if (events) { args.add(directory.resolve("event.csv").toString()); args.add(directory.resolve("area.csv").toString()); }
                ApplicationOptions options = ApplicationOptions.parse(args.toArray(new String[0]));
                Campus campus = new Campus();
                Building building = new Building("B", "B", PlaceKind.LECTURE, 0, 0); campus.addBuilding(building);
                Floor one = new Floor("B-1F", building, "1", 100, 1), three = new Floor("B-3F", building, "3", 100, 1);
                campus.addFloor(one); campus.addFloor(three);
                Link stairs = new Link(LinkType.STAIR, one, three, 40, 40); campus.addLink(stairs);
                Student student = new Student("P", "학생", "", 1, one, 1);
                student.getTimeTable().add(new Schedule("월", 570, 600, three, "", "수업"));
                DataLoader.CampusData data = new DataLoader.CampusData(campus, Collections.singletonList(student), new CampusLayout());
                SimulationEngine engine = Main.createEngine(data, options);
                check.truth("동일 기본 모델에 선택한 엔진 적용", engine.usesElevatorEvents() == events);
                check.same("모든 모드에서09:00 조회 가능", 540, engine.getDayStartMinutes());
                Map<Link, String> ids = new HashMap<Link, String>(); ids.put(stairs, "stair");
                QueryDataContext context = database ? QueryDataContext.mysqlSnapshot(campus, "fixture-db", "fixture-settings", ids) : QueryDataContext.localCsv();
                QueryService service = new QueryService(campus, engine, engine.getCongestionAnalyzer(), context);
                ValidatedQuery query = new ValidatedQuery(QueryCondition.Type.BUILDING_COUNT, "월", 540, building,
                        Collections.singletonList(QueryCondition.Target.FLOOR));
                QueryResult result = service.query(query);
                check.same("선택한 엔진의09:00 인원과 질의 일치", engine.snapshotAt("월", 540).getOccupancy().getBuildingCount(building),
                        result.getSnapshot().getOccupancy().getBuildingCount(building));
                if (events) {
                    check.truth("새 선택 기록 생성", !engine.getElevatorTimeline("월").getChoiceDecisions().isEmpty());
                    check.same("호기별 면적 한도 적용", 1, engine.snapshotAtSeconds("월", 560 * 60).getElevatorStates().get(campus.getElevators().get(0)).getBoardingCapacity());
                    check.same("첫 출발 전의 실제 사건 인원은 미계상", 0, result.getSnapshot().getOccupancy().getBuildingCount(building));
                }
            }
        } finally {
            for (String name : Arrays.asList("walk.csv", "lift.csv", "event.csv", "area.csv")) Files.deleteIfExists(directory.resolve(name));
            Files.deleteIfExists(directory);
        }
    }
    private void guiTime(Assertions check) throws Exception {
        ElevatorAppTimelineTest.Fixture f = new ElevatorAppTimelineTest.Fixture();
        SimulationEngine engine = f.engine();
        CampusFlowFrame frame = new CampusFlowFrame(engine, new CampusLayout(),
                Clock.fixed(Instant.parse("2026-11-29T15:01:23Z"), ZoneOffset.UTC),
                new CampusFlowFrame.TimeNotice() { public void show(String ignored) { } });
        try {
            field(frame, "currentSeconds").setDouble(frame, 83.75); invoke(frame, "refresh");
            invoke(frame, "setPlaying", new Class<?>[] {boolean.class}, true);
            invoke(frame, "alignChatTime");
            check.near("질의 시 화면도 같은 정각으로 정렬", 60, field(frame, "currentSeconds").getDouble(frame), 0);
            check.truth("분 단위 질의 때 재생 정지", !((javax.swing.Timer) field(frame, "timer").get(frame)).isRunning());
            check.truth("정각 기준 안내 표시", ((JLabel) field(frame, "startupNoticeLabel").get(frame)).getText().contains("00:01:00"));
            QueryScreenContext screen = new QueryScreenContext("월", 1, f.building, null, null);
            ValidatedQuery current = new QueryValidator(f.campus, new CampusLayout()).validate(
                    new QueryCondition(QueryCondition.Type.CURRENT_SUMMARY, null, -1, true, null,
                            Collections.singletonList(QueryCondition.Target.FLOOR)), screen);
            QueryResult result = new QueryService(f.campus, engine, engine.getCongestionAnalyzer(), QueryDataContext.localCsv()).query(current);
            check.near("현재 질의와 화면이 같은 사건 시각", ((SimulationSnapshot) field(frame, "snapshot").get(frame)).getTimeSeconds(), result.getSnapshot().getTimeSeconds(), 0);
            ValidatedQuery target = new ValidatedQuery(QueryCondition.Type.SNAPSHOT_RANK, "화", 2, f.building,
                    Collections.singletonList(QueryCondition.Target.FLOOR));
            invoke(frame, "navigateToQuery", new Class<?>[] {ValidatedQuery.class, boolean.class}, target, false);
            check.same("챗봇 지도/층 이동의 요일", "화", (String) field(frame, "currentDay").get(frame));
            check.near("챗봇 시점 이동이 초 커서도 갱신", 120, ((SimulationSnapshot) field(frame, "snapshot").get(frame)).getTimeSeconds(), 0);
            invoke(frame, "setDay", new Class<?>[] {String.class}, "금");
            field(frame, "currentSeconds").setDouble(frame, engine.getDayEndMinutes() * 60.0);
            invoke(frame, "stepSeconds", new Class<?>[] {double.class}, 1.0);
            check.same("초 재생도 금요일 다음 월요일", "월", (String) field(frame, "currentDay").get(frame));
            invoke(frame, "stepSeconds", new Class<?>[] {double.class}, -1.0);
            check.same("초 되감기도 월요일 이전 금요일", "금", (String) field(frame, "currentDay").get(frame));
            check.same("요일 버튼은 챗봇의 평일 정책 유지", 5, ((Map<?, ?>) field(frame, "dayButtons").get(frame)).size());
        } finally { frame.dispose(); }
    }
    private Field field(Object object, String name) throws Exception {
        Field field = object.getClass().getDeclaredField(name); field.setAccessible(true); return field;
    }
    private void invoke(Object object, String name) throws Exception { invoke(object, name, new Class<?>[0]); }
    private void invoke(Object object, String name, Class<?>[] types, Object... values) throws Exception {
        Method method = object.getClass().getDeclaredMethod(name, types); method.setAccessible(true); method.invoke(object, values);
    }
}
