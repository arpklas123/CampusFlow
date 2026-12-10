package campusflow.notification;

import campusflow.model.Campus;
import campusflow.model.CongestionLevel;
import campusflow.model.Days;
import campusflow.model.Floor;
import campusflow.simulation.CongestionAnalyzer;
import campusflow.simulation.Occupancy;
import campusflow.simulation.SimulationEngine;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

/** 화면 커서와 독립된 실제 시각 감시. 엔진과 모델은 읽기만 한다. */
public final class CongestionMonitor implements AutoCloseable {
    public interface Source {
        Campus campus();
        int startMinutes();
        int endMinutes();
        Occupancy at(String day, double seconds);
        CongestionAnalyzer analyzer();
    }
    public interface Persistence { void save(List<NotificationRule> rules) throws IOException; }
    public interface Sink { void deliver(String message); }
    private final Source source;
    private final Clock clock;
    private final Persistence persistence;
    private final Sink sink;
    private List<NotificationRule> rules;
    private final Map<String, Boolean> wasHigh = new HashMap<String, Boolean>();
    private final Map<String, String> states = new HashMap<String, String>();
    private ScheduledExecutorService worker;
    private ZonedDateTime previous;
    private boolean closed;
    private String status = "실제 시각 기준 · 감시 준비";

    public static Source engineSource(final SimulationEngine engine) {
        return new Source() {
            public Campus campus() { return engine.getCampus(); }
            public int startMinutes() { return engine.getDayStartMinutes(); }
            public int endMinutes() { return engine.getDayEndMinutes(); }
            public Occupancy at(String day, double seconds) {
                return (engine.usesElevatorEvents() ? engine.snapshotAtSeconds(day, seconds)
                        : engine.snapshotAt(day, (int) (seconds / 60))).getOccupancy();
            }
            public CongestionAnalyzer analyzer() { return engine.getCongestionAnalyzer(); }
        };
    }
    public CongestionMonitor(Source source, Clock clock, List<NotificationRule> initial,
                             Persistence persistence, Sink sink) {
        this.source = source;
        this.clock = clock.withZone(ZoneId.of("Asia/Seoul"));
        this.rules = new ArrayList<NotificationRule>(initial);
        this.persistence = persistence;
        this.sink = sink;
    }
    public synchronized void start() {
        if (closed || worker != null) return;
        worker = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            public Thread newThread(Runnable task) {
                Thread thread = new Thread(task, "campusflow-notifications");
                thread.setDaemon(true);
                return thread;
            }
        });
        worker.scheduleWithFixedDelay(new Runnable() {
            public void run() { poll(); }
        }, 0, 1, TimeUnit.SECONDS);
    }
    public synchronized List<NotificationRule> rules() { return new ArrayList<NotificationRule>(rules); }
    public synchronized String status() { return status; }
    public synchronized String state(NotificationRule rule) {
        int index = indexOf(rule.key());
        if (index < 0) return "등록되지 않음";
        rule = rules.get(index);
        if (!rule.isAvailable(source.campus())) return "조회 불가";
        if (!rule.isEnabled()) return "꺼짐";
        if (rule.isCompleted()) return "알림 완료 · 다시 등록 가능";
        String state = states.get(rule.key());
        return state == null ? "다음 조회 대기" : state;
    }
    public synchronized void put(NotificationRule rule) throws IOException {
        ensureOpen();
        if (!rule.isAvailable(source.campus())) throw new IOException("정원이 있는 등록 강의동/층만 선택할 수 있습니다.");
        List<NotificationRule> next = rules();
        int index = indexOf(rule.key());
        if (index < 0) {
            if (next.size() >= 200) throw new IOException("알림은 200개까지 등록할 수 있습니다.");
            next.add(rule);
        } else next.set(index, rule);
        persistence.save(next);
        rules = next;
        wasHigh.remove(rule.key());
        states.remove(rule.key());
    }
    public synchronized void remove(NotificationRule rule) throws IOException {
        ensureOpen();
        List<NotificationRule> next = rules();
        int index = indexOf(rule.key());
        if (index < 0) return;
        next.remove(index);
        persistence.save(next);
        rules = next;
        wasHigh.remove(rule.key());
        states.remove(rule.key());
    }
    private int indexOf(String key) {
        for (int i = 0; i < rules.size(); i++) if (rules.get(i).key().equals(key)) return i;
        return -1;
    }
    private void ensureOpen() throws IOException { if (closed) throw new IOException("알림 감시가 종료되었습니다."); }
    /** 공개된 단일 tick으로 고정 Clock·가상 Source를 이용한 경계 검증을 한다. */
    public synchronized void poll() {
        if (closed) return;
        ZonedDateTime now = ZonedDateTime.now(clock);
        if (previous != null) {
            long gap = Duration.between(previous.toInstant(), now.toInstant()).toMillis();
            if (!previous.toLocalDate().equals(now.toLocalDate()) || gap < 0 || gap > 5000) {
                wasHigh.clear();
                states.clear();
            }
        }
        previous = now;
        int weekday = now.getDayOfWeek().getValue();
        double seconds = now.toLocalTime().toSecondOfDay();
        if (weekday > Days.all().size() || seconds < source.startMinutes() * 60.0
                || seconds > source.endMinutes() * 60.0) {
            wasHigh.clear();
            states.clear();
            status = weekday > Days.all().size() ? "일요일은 감시하지 않습니다" : "조회 가능 시간 밖 · 감시 대기";
            return;
        }
        boolean active = false;
        for (NotificationRule rule : rules) if (rule.isEnabled() && !rule.isCompleted() && rule.isAvailable(source.campus())) active = true;
        if (!active) { status = "감시 중인 알림 없음"; return; }
        try {
            String day = Days.all().get(weekday - 1);
            Occupancy occupancy = source.at(day, seconds); // 등록 개수에 관계없이 한 번만 조회
            status = "실제 시각 " + day + " " + now.toLocalTime().withNano(0) + " 기준 감시 중";
            for (int i = 0; i < rules.size(); i++) {
                NotificationRule rule = rules.get(i);
                if (!rule.isEnabled() || rule.isCompleted() || !rule.isAvailable(source.campus())) continue;
                Floor floor = rule.floor(source.campus());
                double ratio = floor == null ? source.analyzer().getBuildingRatio(rule.building(source.campus()), occupancy)
                        : source.analyzer().getFloorRatio(floor, occupancy);
                boolean high = source.analyzer().toLevel(ratio) == CongestionLevel.HIGH;
                boolean transition = Boolean.TRUE.equals(wasHigh.get(rule.key())) && !high;
                if (transition) {
                    List<NotificationRule> next = rules();
                    next.set(i, rule.withState(true, true));
                    // 재시작 중복 방지를 위해 완료 상태를 먼저 저장한다. OS 수신 확인은 보장하지 않는다.
                    persistence.save(next);
                    rules = next;
                    wasHigh.remove(rule.key());
                    sink.deliver(rule.label(source.campus()) + "의 예상 혼잡도가 보통 이하로 내려갔습니다.\n"
                            + now.toLocalDate() + " " + now.toLocalTime().withNano(0) + " · 예상 점유율 "
                            + String.format(java.util.Locale.ROOT, "%.1f%%", ratio * 100) + " · 시간표 기반 예측");
                } else {
                    wasHigh.put(rule.key(), high);
                    states.put(rule.key(), high ? "혼잡 · 완화 대기" : "보통 이하 · 다음 혼잡 이후 감시");
                }
            }
        } catch (IOException failure) {
            status = "알림 완료 저장 실패 · 발송 보류: " + failure.getMessage();
        } catch (RuntimeException failure) {
            wasHigh.clear();
            states.clear();
            status = "알림 조회/전달 실패: " + failure.getClass().getSimpleName();
        }
    }
    @Override
    public synchronized void close() {
        closed = true;
        if (worker != null) worker.shutdownNow();
        worker = null;
        wasHigh.clear();
    }
    public synchronized boolean isClosed() { return closed; }
}
