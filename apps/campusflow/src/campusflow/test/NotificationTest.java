package campusflow.test;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.Floor;
import campusflow.model.PlaceKind;
import campusflow.notification.CongestionMonitor;
import campusflow.notification.NotificationRule;
import campusflow.notification.NotificationSettingsStore;
import campusflow.simulation.CongestionAnalyzer;
import campusflow.simulation.Occupancy;
import campusflow.simulation.SimulationEngine;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** 실제 OS 알림을 보내지 않고 시각·전이·설정·실패 경계를 검증한다. */
public final class NotificationTest implements TestSuite {
    public String getName() { return "예측 혼잡 완화 알림 / 저장 / 시간 경계"; }
    public void run(Assertions check) throws Exception {
        transitions(check);
        timeBoundaries(check);
        failures(check);
        settings(check);
        Source source = new Source();
        SimulationEngine engine = new SimulationEngine(source.campus, Collections.emptyList());
        CongestionMonitor.Source adapter = CongestionMonitor.engineSource(engine);
        check.truth("엔진 어댑터는 기존 캠퍼스 참조", adapter.campus() == source.campus);
        check.same("평균 대기 엔진의 기존 분 단위 조회", engine.snapshotAt("월", 600).getOccupancy().getTotalOnFloors(),
                adapter.at("월", 600 * 60 + 59).getTotalOnFloors());
    }
    private void transitions(Assertions check) throws Exception {
        Fixture f = new Fixture();
        try {
            f.add(f.floorRule);
            f.add(f.buildingRule);
            f.source.count = 79;
            f.tick();
            check.same("처음부터 보통이면 발송하지 않음", 0, f.messages.size());
            check.same("대상 2개여도 스냅샷 1번", 1, f.source.queries);
            check.truth("처음부터 한산한 상태 안내", f.monitor.state(f.floorRule).contains("다음 혼잡"));
            f.source.count = 80; f.tick();
            check.same("정확히 80%는 혼잡", 0, f.messages.size());
            f.source.count = 79; f.tick();
            check.same("층과 건물 각각 완화 알림", 2, f.messages.size());
            check.truth("예측임을 명시", f.messages.get(0).contains("시간표 기반 예측"));
            check.truth("완료 상태 영속화", f.saved.get(0).isCompleted() && f.saved.get(1).isCompleted());
            check.truth("완료 후 UI 상태", f.monitor.state(f.floorRule).contains("완료"));
            f.source.count = 100; f.tick(); f.source.count = 0; f.tick();
            check.same("다시 혼잡해져도 일회성", 2, f.messages.size());
            f.monitor.put(f.floorRule.withState(true, false));
            f.source.count = 100; f.tick(); f.source.count = 10; f.tick();
            check.same("명시적 재등록만 재발송", 3, f.messages.size());
            f.monitor.put(f.floorRule.withState(false, false));
            f.source.count = 100; f.tick(); f.source.count = 1; f.tick();
            check.same("꺼진 대상은 발송하지 않음", 3, f.messages.size());
            f.monitor.put(f.floorRule.withState(true, false)); f.tick();
            check.same("재활성화 직후에는 새 기준", 3, f.messages.size());
            f.source.count = 90; f.tick();
            f.monitor.remove(f.floorRule); f.source.count = 0; f.tick();
            check.same("삭제된 대상 발송 없음", 3, f.messages.size());
            check.same("다른 대상 보존", 1, f.monitor.rules().size());
            List<NotificationRule> copy = f.monitor.rules(); copy.clear();
            check.same("목록 복사본으로 설정 변경 불가", 1, f.monitor.rules().size());
        } finally { f.monitor.close(); }
        Fixture initial = new Fixture();
        try {
            initial.add(initial.floorRule); initial.source.count = 100; initial.tick();
            initial.monitor.put(initial.floorRule); initial.source.count = 0; initial.tick();
            check.same("재등록은 이전 관측 폐기", 0, initial.messages.size());
        } finally { initial.monitor.close(); }
    }
    private void timeBoundaries(Assertions check) throws Exception {
        String[] resets = {"2026-12-07T01:00:12Z", "2026-12-07T00:59:59Z", "2026-12-08T01:00:02Z"};
        for (String reset : resets) {
            Fixture f = new Fixture();
            try {
                f.add(f.floorRule); f.source.count = 100; f.tick();
                f.clock.instant = Instant.parse(reset); f.source.count = 0; f.monitor.poll();
                check.same("절전/시계역행/날짜 변경 후 과거 전이 알림 없음 " + reset, 0, f.messages.size());
                f.source.count = 100; f.tick(); f.source.count = 0; f.tick();
                check.same("새 관측에서는 정상 발송 " + reset, 1, f.messages.size());
            } finally { f.monitor.close(); }
        }
        String[] unsupported = {"2026-12-06T01:00:00Z", "2026-12-07T23:59:59Z", "2026-12-07T12:00:01Z"};
        for (String instant : unsupported) {
            Fixture f = new Fixture();
            try {
                f.add(f.floorRule); f.clock.instant = Instant.parse(instant); f.monitor.poll();
                check.same("범위 밖에 엔진 호출 없음 " + instant, 0, f.source.queries);
                check.same("범위 밖에 발송 없음 " + instant, 0, f.messages.size());
            } finally { f.monitor.close(); }
        }
        Fixture saturday = new Fixture();
        try {
            saturday.add(saturday.floorRule);
            saturday.clock.instant = Instant.parse("2026-12-12T01:00:00Z"); saturday.monitor.poll();
            check.same("토요일을 월요일로 대체하지 않음", "토", saturday.source.lastDay);
            saturday.clock.instant = Instant.parse("2026-12-07T12:00:00Z"); saturday.monitor.poll();
            check.same("조회 종료 정각은 포함", 2, saturday.source.queries);
        } finally { saturday.monitor.close(); }
    }
    private void failures(Assertions check) throws Exception {
        Fixture f = new Fixture();
        try {
            NotificationRule zero = new NotificationRule("B", "Z", true, false);
            NotificationRule missing = new NotificationRule("missing", "", true, false);
            check.truth("정원 0 대상은 조회 불가", !zero.isAvailable(f.source.campus));
            check.truth("누락 ID는 조회 불가", !missing.isAvailable(f.source.campus));
            check.truth("다른 건물의 층 연결 거부", !new NotificationRule("C", "F", true, false).isAvailable(f.source.campus));
            try { f.monitor.put(zero); check.fail("정원 0 등록 허용됨"); } catch (IOException expected) { check.counted(); }
            f.add(f.floorRule); f.source.count = 90; f.tick();
            f.failSave = true; f.source.count = 1; f.tick();
            check.same("저장 실패 시 발송 보류", 0, f.messages.size());
            check.truth("저장 실패 완료 처리 안 함", !f.monitor.rules().get(0).isCompleted());
            check.truth("저장 실패 상태 표시", f.monitor.status().contains("저장 실패"));
            f.failSave = false; f.tick();
            check.same("저장 복구 후 한번만 발송", 1, f.messages.size());
            f.monitor.put(f.floorRule); f.source.count = 90; f.tick();
            f.source.fail = true; f.tick(); f.source.fail = false; f.source.count = 0; f.tick();
            check.same("조회 실패를 가로질러 완화 추정 안 함", 1, f.messages.size());
            f.failSave = true;
            try { f.monitor.remove(f.floorRule); check.fail("삭제 저장 실패 누락"); } catch (IOException expected) { check.counted(); }
            check.same("저장 실패 시 원래 목록 보존", 1, f.monitor.rules().size());
            f.failSave = false;
            f.monitor.start(); f.monitor.close(); f.monitor.close();
            check.truth("종료 멱등적", f.monitor.isClosed());
            int queries = f.source.queries;
            f.monitor.poll();
            check.same("종료 후 엔진 호출 없음", queries, f.source.queries);
            try { f.monitor.put(f.floorRule); check.fail("종료 후 등록 허용"); } catch (IOException expected) { check.counted(); }
        } finally { f.monitor.close(); }
    }
    private void settings(Assertions check) throws Exception {
        Path directory = Files.createTempDirectory("campusflow-notification-test-");
        Path file = directory.resolve("notifications.properties");
        NotificationRule rule = new NotificationRule("한글 건물", "한글 층", true, true);
        try {
            try (NotificationSettingsStore store = new NotificationSettingsStore(file)) {
                check.same("파일 없으면 빈 설정", 0, store.load().size());
                store.save(Arrays.asList(rule));
                List<NotificationRule> restored = store.load();
                check.same("한글 ID 저장 복원", rule.key(), restored.get(0).key());
                check.truth("완료 상태 복원", restored.get(0).isCompleted());
                try (NotificationSettingsStore duplicate = new NotificationSettingsStore(file)) {
                    check.fail("중복 인스턴스 잠금 실패");
                } catch (IOException expected) { check.counted(); }
            }
            try (NotificationSettingsStore reopened = new NotificationSettingsStore(file)) {
                check.same("종료 후 잠금 재사용", 1, reopened.load().size());
                Files.writeString(file, "version=1\ncount=1\nrule.0.enabled=maybe\n");
                String original = Files.readString(file);
                try { reopened.load(); check.fail("손상된 설정 허용"); } catch (IOException expected) { check.counted(); }
                check.same("손상 원본 보존", original, Files.readString(file));
                reopened.save(Collections.<NotificationRule>emptyList());
                check.same("빈 목록 저장 복원", 0, reopened.load().size());
            }
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(directory.resolve("notifications.properties.lock"));
            Files.deleteIfExists(directory);
        }
    }
    private static final class MutableClock extends Clock {
        Instant instant = Instant.parse("2026-12-07T01:00:00Z");
        public Instant instant() { return instant; }
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) {
            final MutableClock outer = this;
            return new Clock() {
                public Instant instant() { return outer.instant; }
                public ZoneId getZone() { return zone; }
                public Clock withZone(ZoneId next) { return outer.withZone(next); }
            };
        }
    }
    private static final class Source implements CongestionMonitor.Source {
        final Campus campus = new Campus();
        final Building building = new Building("B", "테스트관", PlaceKind.LECTURE, 0, 0);
        final Floor floor = new Floor("F", building, "1", 100, 1);
        int count;
        int queries;
        boolean fail;
        String lastDay;
        Source() {
            campus.addBuilding(building); campus.addFloor(floor);
            campus.addFloor(new Floor("Z", building, "2", 0, 0));
            campus.addBuilding(new Building("C", "다른관", PlaceKind.LECTURE, 0, 0));
        }
        public Campus campus() { return campus; }
        public int startMinutes() { return 9 * 60; }
        public int endMinutes() { return 21 * 60; }
        public CongestionAnalyzer analyzer() { return new CongestionAnalyzer(); }
        public Occupancy at(String day, double seconds) {
            queries++; lastDay = day;
            if (fail) throw new IllegalStateException("조회 실패");
            Occupancy occupancy = new Occupancy(); occupancy.addToFloor(floor, count); return occupancy;
        }
    }
    private static final class Fixture {
        final Source source = new Source();
        final MutableClock clock = new MutableClock();
        final List<String> messages = new ArrayList<String>();
        List<NotificationRule> saved = new ArrayList<NotificationRule>();
        boolean failSave;
        final NotificationRule floorRule = new NotificationRule("B", "F", true, false);
        final NotificationRule buildingRule = new NotificationRule("B", "", true, false);
        final CongestionMonitor monitor = new CongestionMonitor(source, clock, Collections.<NotificationRule>emptyList(),
                new CongestionMonitor.Persistence() {
                    public void save(List<NotificationRule> values) throws IOException {
                        if (failSave) throw new IOException("테스트 저장 실패");
                        saved = new ArrayList<NotificationRule>(values);
                    }
                }, new CongestionMonitor.Sink() { public void deliver(String message) {
                    boolean persisted = false;
                    for (NotificationRule rule : saved) {
                        if (message.startsWith(rule.label(source.campus) + "의") && rule.isCompleted()) persisted = true;
                    }
                    if (!persisted) throw new IllegalStateException("완료 저장 전 발송");
                    messages.add(message);
                } });
        void add(NotificationRule rule) throws IOException { monitor.put(rule); }
        void tick() { clock.instant = clock.instant.plusSeconds(1); monitor.poll(); }
    }
}
