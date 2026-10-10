package campusflow.test;

import campusflow.io.DataLoader;
import campusflow.io.DataLoader.CampusData;
import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.PlaceKind;
import campusflow.model.Schedule;
import campusflow.model.Student;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.SimulationSnapshot;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 시뮬레이션이 스스로 만족해야 하는 성질.
 *
 * {@link RegressionTest} 와 성격이 다르다. 회귀 고정값은 <b>현재 구현이 뱉은 값</b>을
 * 받아 적은 것이라 "값이 바뀌었는가"만 답할 수 있고 "값이 옳은가"는 원리적으로
 * 답하지 못한다. 여기서는 구현을 보지 않고 설계 의도에서 끌어낸 성질을 단언한다
 * (docs/DEFECTS.md 결함 4·8).
 *
 * <p><b>엔진 상수를 참조하지 않는다.</b> 처음에는 "이동 소요 ≤ MOVE_WINDOW_MINUTES"
 * 로 썼는데, 그러면 엔진의 창을 10에서 20으로 늘리기만 해도 통과한다 — 모델은 그대로인데
 * 검사만 초록이 된다. 검사 대상을 메커니즘(창)이 아니라 관측 가능한 결과(이동에 걸린
 * 시간)로 옮겼다.
 */
public class InvariantTest implements TestSuite {
    private static final int SHOWN_FAILURES = 5;

    public String getName() {
        return "불변식 (시뮬레이션 성질)";
    }

    public void run(Assertions check) throws IOException {
        travelTakesTime(check);

        CampusData data = new DataLoader().load(new File(DataLoader.DEFAULT_DIRECTORY));
        Campus campus = data.getCampus();
        SimulationEngine engine = new SimulationEngine(campus, data.getStudents());
        headcountIsConserved(check, engine);
        graphDistancesAreSane(check, campus, engine);
    }

    /**
     * <b>학생은 걸린 시간만큼만 이동한다.</b> 거리를 속도로 나눈 시간보다 빨리 도착할 수 없다.
     *
     * 실 데이터가 아니라 손으로 만든 캠퍼스를 쓴다. 옳은 답이 자명해야 검사에 의미가
     * 있기 때문이다 — {@link RouteTest} 와 같은 방식이다.
     *
     * <pre>
     *   기숙사 ──────────── 1,560m ──────────── 강의동
     *   (출발지)                                (10:00 수업)
     *
     *   보행 1.3m/s → 소요 20분. 09:40 이전에 출발해야 제시간에 닿는다.
     * </pre>
     *
     * 엔진이 출발 가능 시점을 고정된 창으로 잡으면 그 창보다 먼 곳에서 온 학생은
     * 출발도 하기 전에 강의실에 나타난다. 여기서는 <b>1분 단위로 훑어 학생이 실제로
     * 어디에 있었는지</b> 를 보고, 출발한 시각과 강의실에 계상된 시각의 간격이
     * 물리적 소요 시간보다 짧으면 실패로 본다.
     */
    private void travelTakesTime(Assertions check) {
        double distance = 1560;                 // 1.3m/s 로 정확히 20분
        double speed = 1.3;
        int classStart = 10 * 60;
        int expectedMinutes = (int) Math.round(distance / speed / 60);

        Campus campus = new Campus();
        Building dorm = new Building("BD", "기숙사", PlaceKind.DORM, 0, 0);
        Building hall = new Building("BH", "강의동", PlaceKind.LECTURE, 0, 0);
        campus.addBuilding(dorm);
        campus.addBuilding(hall);

        Floor origin = new Floor("기숙사-1F", dorm, "1", 0, 0);
        Floor classroom = new Floor("강의동-1F", hall, "1", 100, 1);
        campus.addFloor(origin);
        campus.addFloor(classroom);
        campus.addLink(new Link(LinkType.WALK, origin, classroom, distance, 0));

        Student student = new Student("T-0001", "T-0001", "테스트", 1, origin, speed);
        student.getTimeTable().add(new Schedule("월", classStart, classStart + 50,
                classroom, "101", "테스트 강의"));
        student.getTimeTable().sort();

        List<Student> students = new ArrayList<Student>();
        students.add(student);
        SimulationEngine engine = new SimulationEngine(campus, students);

        // 1분 단위로 훑어 학생이 실제로 어디에 있었는지 기록한다.
        //
        // 하루 첫 수업 전에는 어디에도 계상되지 않는 것이 정상이다 — 다섯 갈래 중
        // '그 외'다. 그러니 "항상 어딘가에 있다"는 불변식이 아니고, 연속성은
        // 이동을 시작한 뒤부터 따진다.
        Link walk = campus.findLink(origin, classroom);
        int onWalkFrom = -1;        // 보도에 올라선 첫 시각
        int inClassFrom = -1;       // 강의실에 계상된 첫 시각
        for (int minute = classStart - 60; minute <= classStart + 5; minute++) {
            SimulationSnapshot snapshot = engine.snapshotAt("월", minute);
            boolean onWalk = snapshot.getOccupancy().getLinkCount(walk) > 0;
            boolean inClass = snapshot.getOccupancy().getFloorCount(classroom) > 0;

            if (onWalkFrom < 0 && onWalk) onWalkFrom = minute;
            if (inClassFrom < 0 && inClass) inClassFrom = minute;

            // 이동을 시작한 뒤로는 끊기지 않아야 한다 (보도 위 또는 강의실)
            if (onWalkFrom >= 0 && minute > onWalkFrom) {
                check.truth("이동 시작 후 학생이 사라지지 않는다 (" + minute + "분)",
                        onWalk || inClass);
            }
        }

        if (onWalkFrom < 0 || inClassFrom < 0) {
            check.fail("이동 또는 도착을 관측하지 못했다 — 보도 진입 " + onWalkFrom
                    + " / 강의실 계상 " + inClassFrom);
            return;
        }

        // 핵심 단언 — 보도에 올라선 시각부터 강의실에 계상된 시각까지의 간격이
        // 거리÷속도보다 짧을 수 없다.
        int observed = inClassFrom - onWalkFrom;
        check.truth(String.format(
                        "이동에 걸린 시간이 물리적 소요보다 짧지 않다 — 관측 %d분 / 필요 %d분"
                                + " (%.0fm ÷ %.1fm/s, 수업 %s)",
                        observed, expectedMinutes, distance, speed,
                        campusflow.model.Schedule.formatTime(classStart)),
                observed >= expectedMinutes);
    }

    /**
     * 캠퍼스 안에 있는 인원은 어느 시각에도 학생 수를 넘지 않는다.
     *
     * 다섯 갈래 배치(수업 중 / 출발 전 / 이동 중 / 도착 후 대기 / 그 외)가 서로를
     * 중복 계상하면 여기서 걸린다.
     */
    private void headcountIsConserved(Assertions check, SimulationEngine engine) {
        int total = engine.getStudents().size();
        for (String day : campusflow.model.Days.all()) {
            for (int minute = engine.getDayStartMinutes();
                 minute <= engine.getDayEndMinutes(); minute += 13) {
                SimulationSnapshot snapshot = engine.snapshotAt(day, minute);
                int onCampus = snapshot.getInClassCount() + snapshot.getWaitingCount()
                        + snapshot.getMovingCount();
                if (onCampus > total) {
                    check.fail("캠퍼스 인원이 학생 수를 넘는다 — " + day + " " + minute
                            + "분: " + onCampus + " > " + total);
                    return;
                }
                check.counted();
            }
        }
    }

    /** 연결된 그래프이므로 어떤 두 층 사이든 경로가 있고, 거리가 음수일 수 없다. */
    private void graphDistancesAreSane(Assertions check, Campus campus,
                                       SimulationEngine engine) {
        List<Floor> floors = campus.getFloors();
        int unreachable = 0;
        for (int i = 0; i < floors.size(); i += 7) {          // 표본
            for (int j = 0; j < floors.size(); j += 11) {
                Floor from = floors.get(i);
                Floor to = floors.get(j);
                if (from.equals(to)) continue;
                if (engine.getRouteFinder().findRoute(from, to).isEmpty()) {
                    check.counted();
                    unreachable++;
                    if (unreachable <= SHOWN_FAILURES) {
                        check.recordFailure("경로가 없다 — " + from.getId() + " → " + to.getId());
                    }
                    continue;
                }
                check.truth("거리가 음수가 아니다: " + from.getId() + " → " + to.getId(),
                        engine.getRouteFinder().getDistance(from, to) >= 0);
            }
        }
        if (unreachable > SHOWN_FAILURES) {
            check.recordFailure("… 경로 없는 조합 " + (unreachable - SHOWN_FAILURES) + "건 더");
        }
    }
}
