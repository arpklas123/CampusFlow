package campusflow.simulation.elevator;

import campusflow.model.Campus;
import campusflow.model.Elevator;
import campusflow.model.Floor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 운행 전 입력을 검증해 시각·요청 ID 순서로 고정한다. 조회에서 변경하지 않는다. */
public final class ElevatorDemand {
    private final List<ElevatorRequest> requests;
    private final List<ElevatorHallCall> hallCalls;

    public ElevatorDemand(Campus campus, List<ElevatorRequest> input) {
        if (campus == null || input == null) {
            throw new IllegalArgumentException("승강기 수요의 캠퍼스와 요청 목록이 필요합니다.");
        }
        Set<String> ids = new HashSet<String>();
        List<ElevatorRequest> ordered = new ArrayList<ElevatorRequest>();
        for (ElevatorRequest request : input) {
            if (request == null || !ids.add(request.getId())) {
                throw new IllegalArgumentException("승강기 요청이 없거나 식별자가 중복됩니다.");
            }
            if (!registered(campus, request.getOrigin()) || !registered(campus, request.getDestination())) {
                throw new IllegalArgumentException("승강기 요청은 캠퍼스에 등록된 층 객체를 참조해야 합니다.");
            }
            boolean served = false;
            for (Elevator elevator : campus.getElevators()) {
                if (elevator.getStops().contains(request.getOrigin())
                        && elevator.getStops().contains(request.getDestination())) {
                    served = true;
                    break;
                }
            }
            if (!served) {
                throw new IllegalArgumentException("승강기 요청의 출발층과 목적층을 함께 서비스하는 호기가 없습니다: "
                        + request.getId());
            }
            ordered.add(request);
        }
        Collections.sort(ordered, new Comparator<ElevatorRequest>() {
            @Override
            public int compare(ElevatorRequest a, ElevatorRequest b) {
                int time = Double.compare(a.getRequestedSeconds(), b.getRequestedSeconds());
                return time == 0 ? a.getId().compareTo(b.getId()) : time;
            }
        });
        List<ElevatorHallCall> calls = new ArrayList<ElevatorHallCall>();
        for (ElevatorRequest request : ordered) calls.add(request.getHallCall());
        requests = Collections.unmodifiableList(ordered);
        hallCalls = Collections.unmodifiableList(calls);
    }

    private static boolean registered(Campus campus, Floor floor) {
        return campus.getFloor(floor.getId()) == floor;
    }

    public List<ElevatorRequest> getRequests() { return requests; }
    public List<ElevatorHallCall> getHallCalls() { return hallCalls; }
}
