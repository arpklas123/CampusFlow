package campusflow.test;

import campusflow.Main;
import campusflow.io.ApplicationOptions;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

public final class ApplicationOptionsTest implements TestSuite {
    public String getName() { return "CSV/DB·사건 모드 실행 옵션과 설정 식별"; }
    public void run(Assertions check) throws Exception {
        ApplicationOptions plain = ApplicationOptions.parse(new String[0]);
        check.truth("기본 CSV·호기 운행", !plain.usesDatabase() && plain.usesElevatorEvents());
        check.truth("DB 화면도 호기 운행", ApplicationOptions.parse(new String[]{"--db"}).usesElevatorEvents());
        check.truth("평균 대기 모델 선택", !ApplicationOptions.parse(new String[]{"--mean-wait"}).usesElevatorEvents());
        ApplicationOptions legacy = ApplicationOptions.parse(new String[] {"csv", "walk", "lift"});
        check.same("기존 CSV 위치 인자", "csv", legacy.getDataDirectory().getPath());
        check.same("기존 보행 위치", "walk", legacy.getWalkScenario().getPath());
        check.same("기존 승강기 위치", "lift", legacy.getElevatorScenario().getPath());
        ApplicationOptions csv = ApplicationOptions.parse(new String[] {"--elevator-events", "csv", "walk", "lift", "event", "area"});
        check.same("사건 CSV 경로", "event", csv.getEventScenario().getPath());
        check.same("면적 CSV 경로", "area", csv.getAreaScenario().getPath());
        for (String[] flags : Arrays.asList(new String[] {"--db", "--elevator-events"}, new String[] {"--elevator-events", "--db"},
                new String[] {"--db-check", "--elevator-events"}, new String[] {"--elevator-events", "--db-check"})) {
            String[] args = new String[] {flags[0], flags[1], "walk", "lift", "event", "area"};
            ApplicationOptions parsed = ApplicationOptions.parse(args);
            check.truth("데이터와 운행 모드를 독립 해석", parsed.usesDatabase() && parsed.usesElevatorEvents());
            check.same("DB 뒤 보행 경로", "walk", parsed.getWalkScenario().getPath());
            check.same("DB 뒤 면적 경로", "area", parsed.getAreaScenario().getPath());
            check.truth("DB 검사 플래그 보존", parsed.checksDatabase() == (flags[0].equals("--db-check") || flags[1].equals("--db-check")));
        }
        ApplicationOptions db = ApplicationOptions.parse(new String[] {"--db", "walk", "lift"});
        check.truth("기존 DB 실행 유지", db.usesDatabase() && !db.usesElevatorEvents() && !db.checksDatabase());
        check.same("기존 DB 승강기 경로", "lift", db.getElevatorScenario().getPath());
        for (String[] invalid : Arrays.asList(new String[] {"--unknown"}, new String[] {"--db", "--db-check"},
                new String[] {"--elevator-events", "--elevator-events"}, new String[] {"csv", "--db"},
                new String[] {""}, new String[] {null}, new String[] {"a", "b", "c", "d"})) {
            boolean rejected = false;
            try { ApplicationOptions.parse(invalid); } catch (IllegalArgumentException expected) { rejected = true; }
            check.truth("모호한 실행 인자를 파일 경로로 묵인하지 않음", rejected);
        }
        Path directory = Files.createTempDirectory("campusflow-mode-settings-");
        String[] names = {"campus_places.csv", "campus_walks.csv", "dorm_display_names.csv", "walk.csv", "lift.csv", "event.csv", "area.csv"};
        try {
            for (String name : names) Files.writeString(directory.resolve(name), "fixture", StandardCharsets.UTF_8);
            ApplicationOptions events = ApplicationOptions.parse(new String[] {"--db", "--elevator-events",
                    directory.resolve("walk.csv").toString(), directory.resolve("lift.csv").toString(),
                    directory.resolve("event.csv").toString(), directory.resolve("area.csv").toString()});
            ApplicationOptions mean = ApplicationOptions.parse(new String[] {"--db", directory.resolve("walk.csv").toString(), directory.resolve("lift.csv").toString()});
            String before = Main.settingsVersion(events, directory.toFile());
            String meanBefore = Main.settingsVersion(mean, directory.toFile());
            Files.writeString(directory.resolve("event.csv"), "changed event", StandardCharsets.UTF_8);
            String changedEvent = Main.settingsVersion(events, directory.toFile());
            check.truth("운행 CSV 변경은 DB 조회 근거 버전에 반영", !before.equals(changedEvent));
            Files.writeString(directory.resolve("area.csv"), "changed area", StandardCharsets.UTF_8);
            check.truth("면적 CSV 변경도 반영", !changedEvent.equals(Main.settingsVersion(events, directory.toFile())));
            check.same("미사용 사건 설정은 평균 모드 버전에 영향 없음", meanBefore, Main.settingsVersion(mean, directory.toFile()));
            check.truth("같은 데이터라도 운행 모드를 구분", !meanBefore.equals(before));
            Path entrances=directory.resolve("campus_entrances.csv");
            String beforeEntrance=Main.settingsVersion(events,directory.toFile());
            Files.writeString(entrances,"buildingId,floorId,source\nB04,원화-2F,fixture\n",StandardCharsets.UTF_8);
            check.truth("출입층 설정 추가는 DB 근거 버전 변경",!beforeEntrance.equals(Main.settingsVersion(events,directory.toFile())));
            check.truth("출입층은 평균 모드에도 적용되는 설정",!meanBefore.equals(Main.settingsVersion(mean,directory.toFile())));
            Files.delete(entrances);
        } finally {
            for (String name : names) Files.deleteIfExists(directory.resolve(name));
            Files.deleteIfExists(directory);
        }
    }
}
