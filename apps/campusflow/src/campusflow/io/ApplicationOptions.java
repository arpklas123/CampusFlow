package campusflow.io;

import java.io.File;

/** 입력 데이터와 운행 모드를 독립적으로 고르는 시작 옵션. 환경/DB에 접근하지 않는다. */
public final class ApplicationOptions {
    private final boolean database, databaseCheck, elevatorEvents;
    private final File dataDirectory, walkScenario, elevatorScenario, eventScenario, areaScenario;

    private ApplicationOptions(boolean database, boolean databaseCheck, boolean elevatorEvents, File[] paths) {
        this.database = database; this.databaseCheck = databaseCheck; this.elevatorEvents = elevatorEvents;
        dataDirectory = paths[0]; walkScenario = paths[1]; elevatorScenario = paths[2];
        eventScenario = paths[3]; areaScenario = paths[4];
    }
    public static ApplicationOptions parse(String[] args) {
        if (args == null) throw new IllegalArgumentException("실행 인자 목록이 필요합니다.");
        boolean database = false, check = false, events = false;
        int at = 0;
        while (at < args.length && args[at] != null && args[at].startsWith("--")) {
            String flag = args[at++];
            if ("--db".equals(flag) || "--db-check".equals(flag)) {
                if (database) throw new IllegalArgumentException("DB 실행 옵션을 중복 지정할 수 없습니다.");
                database = true; check = "--db-check".equals(flag);
            } else if ("--elevator-events".equals(flag)) {
                if (events) throw new IllegalArgumentException("사건 운행 옵션을 중복 지정할 수 없습니다.");
                events = true;
            } else throw new IllegalArgumentException("지원하지 않는 실행 옵션입니다: " + flag);
        }
        int limit = (database ? 2 : 3) + (events ? 2 : 0);
        if (args.length - at > limit) throw new IllegalArgumentException("실행 모드의 경로 인자 수를 확인하세요.");
        for (int i = at; i < args.length; i++) {
            if (args[i] == null || args[i].isBlank() || args[i].startsWith("--")) {
                throw new IllegalArgumentException("실행 옵션은 경로 앞에, 경로는 비어 있지 않게 지정하세요.");
            }
        }
        File[] paths = new File[] {new File(DataLoader.DEFAULT_DIRECTORY), new File(WalkScenarioLoader.DEFAULT_FILE),
                new File(ElevatorLoader.DEFAULT_FILE), new File(ElevatorEventLoader.DEFAULT_FILE),
                new File("data/elevator_area_scenario.csv")};
        int firstPath = database ? 1 : 0;
        for (int i = at; i < args.length; i++) paths[firstPath + i - at] = new File(args[i]);
        return new ApplicationOptions(database, check, events, paths);
    }
    public boolean usesDatabase() { return database; }
    public boolean checksDatabase() { return databaseCheck; }
    public boolean usesElevatorEvents() { return elevatorEvents; }
    public File getDataDirectory() { return dataDirectory; }
    public File getWalkScenario() { return walkScenario; }
    public File getElevatorScenario() { return elevatorScenario; }
    public File getEventScenario() { return eventScenario; }
    public File getAreaScenario() { return areaScenario; }
    public String getSimulationMode() { return elevatorEvents ? "elevator-events-v1" : "mean-wait-v1"; }
}
