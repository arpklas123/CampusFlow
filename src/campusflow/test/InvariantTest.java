package campusflow.test;

import campusflow.io.DataLoader;
import campusflow.io.DataLoader.CampusData;
import campusflow.model.Campus;
import campusflow.model.Floor;
import campusflow.model.Schedule;
import campusflow.model.Student;
import campusflow.simulation.SimulationEngine;

import java.io.File;
import java.io.IOException;

/**
 * 시뮬레이션이 스스로 만족해야 하는 성질.
 *
 * {@link RegressionTest} 와 성격이 다르다. 회귀 고정값은 <b>현재 구현이 뱉은 값</b>을
 * 받아 적은 것이라 "값이 바뀌었는가"만 답할 수 있고 "값이 옳은가"는 원리적으로
 * 답하지 못한다. 여기서는 구현을 보지 않고 설계 의도에서 끌어낸 불변식을 단언한다.
 *
 * 그래서 이 묶음은 <b>구현이 틀리면 실패한다</b> — 고정값 대조로는 잡히지 않던
 * 결함이 여기서 걸린다 (docs/DEFECTS.md 결함 4·8).
 */
public class InvariantTest implements TestSuite {
    private static final int SHOWN_FAILURES = 5;

    /** {@code SimulationEngine.MOVE_WINDOW_MINUTES} 와 같아야 한다. */
    private static final int MOVE_WINDOW_MINUTES = 10;

    public String getName() {
        return "불변식 (시뮬레이션 성질)";
    }

    public void run(Assertions check) throws IOException {
        CampusData data = new DataLoader().load(new File(DataLoader.DEFAULT_DIRECTORY));
        Campus campus = data.getCampus();
        SimulationEngine engine = new SimulationEngine(campus, data.getStudents());

        arrivalIsReachable(check, data, engine);
        graphDistancesAreSane(check, campus, engine);
    }

    /**
     * 수업 시작 시각에 강의실 층으로 계상되는 학생은 <b>그 시각까지 실제로 도착할 수
     * 있어야 한다.</b>
     *
     * 엔진은 출발 가능 시점을 {@code 수업시작 - MOVE_WINDOW_MINUTES} 로 잡는데,
     * 이동 소요가 그 창을 넘으면 도착하지 못한 채 강의실에 나타난다. 그만큼의 보도
     * 통행이 집계에서 빠지므로 이동 수치가 하한값이 된다.
     */
    private void arrivalIsReachable(Assertions check, CampusData data,
                                    SimulationEngine engine) {
        int window = MOVE_WINDOW_MINUTES * 60;
        int violations = 0;
        int examined = 0;
        double worstMinutes = 0;
        String worstCase = "-";

        for (Student student : data.getStudents()) {
            Floor origin = student.getStartFloor();
            if (origin == null || student.getTimeTable() == null) continue;

            for (String day : campusflow.model.Days.all()) {
                Schedule first = firstClassOn(student, day);
                if (first == null) continue;
                examined++;

                double distance = engine.getRouteFinder().getDistance(origin, first.getFloor());
                double seconds = distance / student.getWalkingSpeed();
                if (seconds <= window) {
                    check.counted();
                    continue;
                }

                violations++;
                double minutes = seconds / 60;
                if (minutes > worstMinutes) {
                    worstMinutes = minutes;
                    worstCase = student.getStudentId() + " " + day + " "
                            + origin.getId() + " → " + first.getFloor().getId();
                }
                if (violations <= SHOWN_FAILURES) {
                    check.fail(String.format(
                            "이동 창을 넘는다 — %s %s  %s → %s  %.0fm / %.1f분 (창 %d분)",
                            student.getStudentId(), day, origin.getId(),
                            first.getFloor().getId(), distance, minutes,
                            MOVE_WINDOW_MINUTES));
                }
            }
        }

        if (violations > SHOWN_FAILURES) {
            check.fail(String.format(
                    "… 이동 창을 넘는 학생·요일 조합 %,d건 더 (전체 %,d건 중 %,d건, %.1f%%)"
                            + " · 최악 %.1f분 — %s",
                    violations - SHOWN_FAILURES, examined, violations,
                    violations * 100.0 / Math.max(1, examined), worstMinutes, worstCase));
        }
        check.truth("첫 수업 조합을 실제로 검사했다", examined > 0);
    }

    /** 연결된 그래프이므로 어떤 두 층 사이든 경로가 있고, 거리가 음수일 수 없다. */
    private void graphDistancesAreSane(Assertions check, Campus campus,
                                       SimulationEngine engine) {
        java.util.List<Floor> floors = campus.getFloors();
        int unreachable = 0;
        for (int i = 0; i < floors.size(); i += 7) {          // 표본
            for (int j = 0; j < floors.size(); j += 11) {
                Floor from = floors.get(i);
                Floor to = floors.get(j);
                if (from.equals(to)) continue;
                if (engine.getRouteFinder().findRoute(from, to).isEmpty()) {
                    unreachable++;
                    if (unreachable <= SHOWN_FAILURES) {
                        check.fail("경로가 없다 — " + from.getId() + " → " + to.getId());
                    }
                    continue;
                }
                check.truth("거리가 음수가 아니다: " + from.getId() + " → " + to.getId(),
                        engine.getRouteFinder().getDistance(from, to) >= 0);
            }
        }
        if (unreachable > SHOWN_FAILURES) {
            check.fail("… 경로 없는 조합 " + (unreachable - SHOWN_FAILURES) + "건 더");
        }
    }

    private Schedule firstClassOn(Student student, String day) {
        Schedule first = null;
        for (Schedule schedule : student.getTimeTable().getSchedules()) {
            if (!day.equals(schedule.getDay())) continue;
            if (first == null || schedule.getStartMinutes() < first.getStartMinutes()) {
                first = schedule;
            }
        }
        return first;
    }
}
