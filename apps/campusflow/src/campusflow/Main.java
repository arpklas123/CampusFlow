package campusflow;

import campusflow.gui.CampusFlowFrame;
import campusflow.io.DataLoader;
import campusflow.io.EnvFile;
import campusflow.io.MySqlDataLoader;
import campusflow.io.WalkScenarioLoader;
import campusflow.io.ElevatorLoader;
import campusflow.io.DataLoader.CampusData;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.SimulationSnapshot;
import campusflow.simulation.query.QueryDataContext;
import campusflow.simulation.query.QueryFlow;
import campusflow.simulation.query.QueryPrompt;
import campusflow.simulation.query.QueryService;
import campusflow.simulation.query.QueryValidator;
import campusflow.model.Floor;
import campusflow.model.Schedule;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;

public class Main {
    public static void main(String[] args) {
        // 경로는 apps/campusflow에서 실행할 때를 기준으로 한다.
        boolean checkDatabase = args.length > 0 && "--db-check".equals(args[0]);
        boolean useDatabase = checkDatabase || args.length > 0 && "--db".equals(args[0]);
        File dataDirectory = new File(!useDatabase && args.length > 0 ? args[0] : DataLoader.DEFAULT_DIRECTORY);
        File scenarioFile = new File(args.length > 1 ? args[1] : WalkScenarioLoader.DEFAULT_FILE);
        File elevatorFile = new File(args.length > 2 ? args[2] : ElevatorLoader.DEFAULT_FILE);

        try {
            long started = System.currentTimeMillis();
            File layoutDirectory = new File(DataLoader.LAYOUT_DIRECTORY);
            Path[] projectSettings = {
                layoutDirectory.toPath().resolve("campus_places.csv"),
                layoutDirectory.toPath().resolve("campus_walks.csv"),
                layoutDirectory.toPath().resolve("dorm_display_names.csv"),
                scenarioFile.toPath(), elevatorFile.toPath()
            };
            String settingsVersion = useDatabase ? MySqlDataLoader.settingsVersion(projectSettings) : "";
            MySqlDataLoader.Snapshot database = useDatabase
                    ? new MySqlDataLoader().load(EnvFile.resolve(Path.of("../..").toAbsolutePath().normalize()), layoutDirectory)
                    : null;
            final CampusData data = database == null ? new DataLoader().load(dataDirectory) : database.campusData();
            final SimulationEngine engine = engine(data, scenarioFile, elevatorFile);
            final QueryDataContext context = database == null ? QueryDataContext.localCsv()
                    : QueryDataContext.mysqlSnapshot(data.getCampus(), database.version(), settingsVersion, database.linkIds());
            if (useDatabase && !settingsVersion.equals(MySqlDataLoader.settingsVersion(projectSettings))) {
                throw new IOException("로딩 도중 프로젝트 지도·시나리오 CSV가 변경되었습니다. 다시 실행하세요.");
            }
            System.out.println((useDatabase ? "MySQL 읽기 전용" : "로컬 CSV") + " 데이터 로딩 완료 "
                    + (System.currentTimeMillis() - started) + "ms"
                    + " — 장소(실외 포함) " + data.getCampus().getBuildings().size()
                    + " / 경로 노드 " + data.getCampus().getFloors().size()
                    + " / 간선 " + data.getCampus().getLinks().size()
                    + " / 학생 " + data.getStudents().size()
                    + " / 지도 지점 " + data.getLayout().getPlaces().size());
            if (checkDatabase) {
                System.out.println("DB 테이블 건수: " + database.rowCounts());
                System.out.println("DB 기본 입력 버전: " + context.getDbDatasetId());
                System.out.println("프로젝트 설정 CSV 버전: " + context.getSettingsId());
                CampusData csv = new DataLoader().load(dataDirectory);
                SimulationEngine csvEngine = engine(csv, scenarioFile, elevatorFile);
                boolean matches = compare(engine, csvEngine);
                matches = compareChat(data, engine, context, csv, csvEngine) && matches;
                if (!matches) System.exit(2);
                return;
            }
            SwingUtilities.invokeLater(new Runnable() {
                @Override
                public void run() { new CampusFlowFrame(engine, data.getLayout(), context).setVisible(true); }
            });
        } catch (Exception failure) {
            String message = failure.getMessage();
            if (useDatabase && !(failure instanceof IOException)) {
                message = "DB 기본 데이터 또는 프로젝트 설정이 시뮬레이터 모델과 일치하지 않습니다.";
            }
            final String notice = "CampusFlow 실행 중 오류가 발생했습니다.\n" + message;
            System.err.println(notice);
            if (checkDatabase) System.exit(1);
            SwingUtilities.invokeLater(new Runnable() {
                @Override
                public void run() { JOptionPane.showMessageDialog(null, notice, "오류", JOptionPane.ERROR_MESSAGE); }
            });
        }
    }

    private static SimulationEngine engine(CampusData data, File scenarioFile, File elevatorFile) throws IOException {
        new ElevatorLoader().load(elevatorFile, data.getCampus());
        return new SimulationEngine(data.getCampus(), data.getStudents(),
                new WalkScenarioLoader().load(scenarioFile, data.getCampus()));
    }

    private static boolean compare(SimulationEngine database, SimulationEngine csv) {
        boolean matches = true;
        for (String day : Arrays.asList("월", "화")) {
            for (String time : Arrays.asList("09:00", "10:30", "14:30")) {
                int minutes = Schedule.parseTime(time);
                SimulationSnapshot db = database.snapshotAt(day, minutes);
                SimulationSnapshot local = csv.snapshotAt(day, minutes);
                int differentFloors = 0;
                int dbCount = 0;
                int csvCount = 0;
                for (Floor floor : database.getCampus().getFloors()) {
                    Floor csvFloor = csv.getCampus().getFloor(floor.getId());
                    int dbFloorCount = db.getOccupancy().getFloorCount(floor);
                    int csvFloorCount = csvFloor == null ? 0 : local.getOccupancy().getFloorCount(csvFloor);
                    dbCount += dbFloorCount;
                    if (csvFloor == null || dbFloorCount != csvFloorCount) differentFloors++;
                }
                for (Floor floor : csv.getCampus().getFloors()) {
                    csvCount += local.getOccupancy().getFloorCount(floor);
                    if (database.getCampus().getFloor(floor.getId()) == null) differentFloors++;
                }
                System.out.printf("%s요일 %s: 층 재실 DB %d / CSV %d, 이동 DB %d / CSV %d, 불일치 층 %d%n",
                        day, time, dbCount, csvCount, db.getMovingCount(), local.getMovingCount(), differentFloors);
                if (differentFloors != 0 || db.getMovingCount() != local.getMovingCount()) matches = false;
            }
        }
        return matches;
    }

    private static boolean compareChat(CampusData database, SimulationEngine dbEngine, QueryDataContext context,
                                       CampusData csv, SimulationEngine csvEngine) throws IOException, InterruptedException {
        String question = "{\"query_type\":\"snapshot_rank\",\"day\":\"월\",\"time\":\"14:30\","
                + "\"building_id\":\"B03\",\"targets\":[\"floor\"],\"metric\":\"occupancy_ratio\"}";
        QueryFlow dbFlow = queryFlow(database, dbEngine, context);
        QueryFlow csvFlow = queryFlow(csv, csvEngine, QueryDataContext.localCsv());
        QueryFlow.ChatAnswer db = dbFlow.answerForChat(question, null);
        QueryFlow.ChatAnswer local = csvFlow.answerForChat(question, null);
        checkChatOrigins(db, local, context);
        boolean matches = db.getSummary().equals(local.getSummary());
        System.out.println("공학관 월요일 14:30 챗봇 조회: DB·CSV 출처 구분 확인, 요약 " + (matches ? "일치" : "불일치"));

        String rangeQuestion = "월요일 11시에서 13시 사이 인문관 3층 혼잡도";
        QueryFlow.ChatAnswer dbRange = dbFlow.answerFloorRange(
                new QueryPrompt(database.getCampus(), database.getLayout(), database.getStudents()).prepare(rangeQuestion));
        QueryFlow.ChatAnswer csvRange = csvFlow.answerFloorRange(
                new QueryPrompt(csv.getCampus(), csv.getLayout(), csv.getStudents()).prepare(rangeQuestion));
        checkChatOrigins(dbRange, csvRange, context);
        boolean rangeMatches = dbRange.getSummary().equals(csvRange.getSummary())
                && dbRange.getEvidence().contains("121회") && csvRange.getEvidence().contains("121회");
        System.out.println("인문관 3층 월요일 11:00~13:00 챗봇 조회: DB·CSV 출처 구분 확인, 요약 "
                + (rangeMatches ? "일치" : "불일치"));
        return matches && rangeMatches;
    }

    private static void checkChatOrigins(QueryFlow.ChatAnswer db, QueryFlow.ChatAnswer local, QueryDataContext context)
            throws IOException {
        if (!db.getEvidence().contains("DB 기본 입력 기반 시뮬레이션")
                || !db.getEvidence().contains(context.getDbDatasetId())
                || !db.getEvidence().contains(context.getSettingsId())
                || !local.getEvidence().contains("로컬 프로젝트 CSV 기반 시뮬레이션")) {
            throw new IOException("챗봇 조회 결과의 입력 출처를 확인할 수 없습니다.");
        }
    }

    private static QueryFlow queryFlow(CampusData data, SimulationEngine engine, QueryDataContext source) {
        return new QueryFlow(new QueryValidator(data.getCampus(), data.getLayout()),
                new QueryService(data.getCampus(), engine, engine.getCongestionAnalyzer(), source, data.getLayout()));
    }
}
