package campusflow.test;

import campusflow.io.DataLoader;
import campusflow.io.DataLoader.CampusData;
import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.PlaceKind;
import campusflow.model.Student;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.SimulationSnapshot;

import java.io.File;
import java.io.IOException;

/**
 * 추출 산출물의 회귀 고정값.
 *
 * {@code tools/extract.py} 가 바뀌었을 때 알아채기 위한 것이다. 여기가 깨지면
 * 버그일 수도 있고 의도한 변경일 수도 있다 — 확인하고 값을 갱신할 것.
 *
 * 시뮬레이션 순수성도 함께 본다. 같은 (요일, 시각)이면 언제나 같은 결과여야
 * 되감기와 임의 시점 조회가 성립한다.
 */
public class RegressionTest implements TestSuite {
    // 2026-2학기 최종 시간표 1,527개 분반과 합성 학생 8,826명 기준.
    // 이전 8,096명·1,661개 분반 버전에서 입력 원본이 바뀌었으므로 고정값을 갱신했다.
    //
    // 노드는 강의동만이 아니다. 생활관·정류장·교문은 출발 지점이고
    // 편의시설·운동장은 보행로 분기점이라 전부 노드다 (이슈 #14).
    // 2026-10-29: 실제 장소 32 + 합류점 35 + 대표 진입점 11. 경로 형상을 수정했다.
    private static final int BUILDINGS = 78;
    private static final int LECTURE_BUILDINGS = 11;
    private static final int FLOORS = 115;
    private static final int LECTURE_FLOORS = 48;
    private static final int STAIR_LINKS = 37;
    private static final int WALK_LINKS = 90;
    private static final int STUDENTS = 8826;
    // 2026-11-01: 학군후보생 자격 제한과 건축·식품 세부전공 배정을 보정했다.
    private static final int IN_CLASS_TUESDAY_1030 = 4395;
    // 최종본의 가장 이른 대면 수업은 09:30이다. 실외 합류망의 최장 등교 시간 17분을 앞당긴다.
    private static final int DAY_START = 9 * 60 + 13;   // 09:13
    private static final int DAY_END = 22 * 60 + 20;    // 22:20

    public String getName() {
        return "회귀 고정값 (추출 산출물)";
    }

    public void run(Assertions check) throws IOException {
        CampusData data = new DataLoader().load(new File(DataLoader.DEFAULT_DIRECTORY));
        Campus campus = data.getCampus();

        check.same("노드 건물 수", BUILDINGS, campus.getBuildings().size());
        check.same("층 노드 수", FLOORS, campus.getFloors().size());
        check.same("학생 수", STUDENTS, data.getStudents().size());

        int lectureBuildings = 0;
        for (Building building : campus.getBuildings()) {
            if (building.isLecture()) lectureBuildings++;
        }
        check.same("강의동 수", LECTURE_BUILDINGS, lectureBuildings);

        int lectureFloors = 0;
        for (Floor floor : campus.getFloors()) {
            if (floor.getBuilding().isLecture()) lectureFloors++;
        }
        check.same("강의동 층 수", LECTURE_FLOORS, lectureFloors);

        // 강의가 없는 노드는 층이 하나뿐이고 정원이 0이어야 한다.
        for (Building building : campus.getBuildings()) {
            if (building.isLecture()) continue;
            check.same("비강의 노드는 층 하나: " + building.getName(),
                    1, building.getFloors().size());
            check.same("비강의 노드는 정원 0: " + building.getName(),
                    0, building.getCapacity());
        }

        int stairs = 0;
        int walks = 0;
        for (Link link : campus.getLinks()) {
            if (link.getType() == LinkType.STAIR) stairs++;
            if (link.getType() == LinkType.WALK) walks++;
        }
        check.same("계단 간선 수", STAIR_LINKS, stairs);
        check.same("보도 간선 수", WALK_LINKS, walks);
        check.same("간선 총수", STAIR_LINKS + WALK_LINKS, campus.getLinks().size());

        SimulationEngine engine = new SimulationEngine(campus, data.getStudents());
        check.same("하루 시작", DAY_START, engine.getDayStartMinutes());
        check.same("하루 끝", DAY_END, engine.getDayEndMinutes());

        SimulationSnapshot peak = engine.snapshotAt("화", 10 * 60 + 30);
        check.same("동시 수업 (화 10:30)", IN_CLASS_TUESDAY_1030, peak.getInClassCount());

        // 순수성 — 다른 시점 조회가 결과를 오염시키지 않아야 한다.
        engine.snapshotAt("월", 9 * 60);
        SimulationSnapshot first = engine.snapshotAt("수", 15 * 60);
        engine.snapshotAt("금", 20 * 60);
        SimulationSnapshot second = engine.snapshotAt("수", 15 * 60);
        check.same("순수성 — 수업 인원", first.getInClassCount(), second.getInClassCount());
        check.same("순수성 — 이동 인원", first.getMovingCount(), second.getMovingCount());
        check.same("순수성 — 대기 인원", first.getWaitingCount(), second.getWaitingCount());

        // 되감기
        engine.snapshotAt("화", 10 * 60 + 30);
        SimulationSnapshot again = engine.snapshotAt("수", 15 * 60);
        check.same("되감기 — 수업 인원", first.getInClassCount(), again.getInClassCount());
        check.same("되감기 — 이동 인원", first.getMovingCount(), again.getMovingCount());

        // 인원 배치는 다섯 갈래이고 앞의 넷이 이어져 있어야 한다.
        // 쉬는시간에도 층 인원이 0으로 끊기면 안 된다.
        SimulationSnapshot breakTime = engine.snapshotAt("목", 9 * 60 + 25);
        check.truth("쉬는시간에 이동 인원이 잡힌다", breakTime.getMovingCount() > 0);
        check.truth("쉬는시간에도 층에 사람이 있다",
                breakTime.getOccupancy().getTotalOnFloors() > 0);

        checkOrigins(check, data);
    }

    /**
     * 학생 출발 지점.
     *
     * 예전에는 '주중 가장 이른 수업이 열리는 층'이라는 대용값이라 그날 첫 수업이
     * 그 층이면 등교 이동이 아예 발생하지 않았다. 이제 생활관이나 캠퍼스 진입
     * 지점에서 출발한다 (이슈 #14).
     */
    private void checkOrigins(Assertions check, CampusData data) {
        int dorm = 0;
        int entrance = 0;
        for (Student student : data.getStudents()) {
            Floor origin = student.getStartFloor();
            if (origin == null) {
                check.fail("출발 층이 없다: " + student.getStudentId());
                continue;
            }
            PlaceKind kind = origin.getBuilding().getKind();
            if (kind == PlaceKind.DORM) {
                dorm++;
            } else if (kind == PlaceKind.GATE || kind == PlaceKind.STOP) {
                entrance++;
            } else {
                check.fail("출발 지점이 생활관·교문·정류장이 아니다: "
                        + student.getStudentId() + " → " + origin.getId()
                        + " (" + kind.getDescription() + ")");
                continue;
            }
            check.counted();
        }

        check.same("출발 지점 합계", data.getStudents().size(), dorm + entrance);

        check.same("기숙사생 수", 2460, dorm);
        check.same("통학생 수", 6366, entrance);
    }
}
