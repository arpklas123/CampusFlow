package campusflow.test;

import campusflow.io.DataLoader;
import campusflow.io.DataLoader.CampusData;
import campusflow.model.Campus;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.Schedule;
import campusflow.model.Student;
import campusflow.model.TimeTable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 참조 무결성과 그래프 연결성.
 *
 * 지금은 {@code DataLoader} 의 로딩 시 검증이 유일한 방어선이다 (이슈 #12 참고).
 * 여기서 한 번 더 고정해 둔다.
 */
public class IntegrityTest implements TestSuite {
    private static final int SHOWN_FAILURES = 5;

    public String getName() {
        return "참조 무결성 · 그래프 연결성";
    }

    public void run(Assertions check) throws IOException {
        CampusData data = new DataLoader().load(new File(DataLoader.DEFAULT_DIRECTORY));
        Campus campus = data.getCampus();

        Set<Floor> known = new HashSet<Floor>(campus.getFloors());

        // 간선의 양끝
        for (Link link : campus.getLinks()) {
            check.truth("간선 출발 층이 캠퍼스에 있다: " + link.getName(),
                    known.contains(link.getFrom()));
            check.truth("간선 도착 층이 캠퍼스에 있다: " + link.getName(),
                    known.contains(link.getTo()));
            check.truth("간선이 자기 자신을 잇지 않는다: " + link.getName(),
                    !link.getFrom().equals(link.getTo()));
            check.truth("간선 거리가 양수다: " + link.getName(), link.getDistance() > 0);
        }

        // 학생 출발 층
        int missingStart = 0;
        for (Student student : data.getStudents()) {
            check.counted();
            if (student.getStartFloor() == null || !known.contains(student.getStartFloor())) {
                missingStart++;
                if (missingStart <= SHOWN_FAILURES) {
                    check.recordFailure("학생 출발 층이 캠퍼스에 없다: " + student.getStudentId());
                }
            }
        }
        if (missingStart > SHOWN_FAILURES) {
            check.recordFailure("… 출발 층 없는 학생 " + (missingStart - SHOWN_FAILURES) + "명 더");
        }

        // 수업 배정
        int badSchedules = 0;
        int checkedSchedules = 0;
        for (Student student : data.getStudents()) {
            TimeTable timeTable = student.getTimeTable();
            if (timeTable == null) continue;
            for (Schedule schedule : timeTable.getSchedules()) {
                checkedSchedules++;
                check.counted();
                boolean valid = schedule.getFloor() != null
                        && known.contains(schedule.getFloor())
                        && schedule.getStartMinutes() < schedule.getEndMinutes();
                if (valid) {
                    continue;
                }
                badSchedules++;
                if (badSchedules <= SHOWN_FAILURES) {
                    check.recordFailure("수업 배정이 잘못됨 — " + student.getStudentId() + " "
                            + schedule.getDay() + " " + schedule.getDisplayText());
                }
            }
        }
        if (badSchedules > SHOWN_FAILURES) {
            check.recordFailure("… 잘못된 수업 배정 " + (badSchedules - SHOWN_FAILURES) + "건 더");
        }
        check.truth("수업 배정을 실제로 검사했다", checkedSchedules > 0);

        // 그래프가 하나로 이어지는가 — 축척 확정 전에는 건물별 11조각이었다 (이슈 #8).
        check.same("연결 요소가 전체 층을 덮는다",
                campus.getFloors().size(), reachableCount(campus));
    }

    private int reachableCount(Campus campus) {
        List<Floor> floors = campus.getFloors();
        if (floors.isEmpty()) return 0;

        Set<Floor> reached = new HashSet<Floor>();
        List<Floor> pending = new ArrayList<Floor>();
        pending.add(floors.get(0));
        reached.add(floors.get(0));
        while (!pending.isEmpty()) {
            Floor current = pending.remove(pending.size() - 1);
            for (Link link : campus.getAdjacentLinks(current)) {
                Floor next = link.getOther(current);
                if (reached.add(next)) pending.add(next);
            }
        }
        return reached.size();
    }
}
