package campusflow.simulation.query;

import campusflow.model.*;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.elevator.*;
import java.util.*;

/** 시간표를 재실행하거나 실제 승객을 추가하지 않는 가상 1인 비교. */
final class RouteComparisonService {
    static final double WALKING_SPEED=1.3;
    private final Campus campus;
    private final SimulationEngine engine;
    RouteComparisonService(Campus campus, SimulationEngine engine) { this.campus=campus; this.engine=engine; }

    RouteComparisonRequest validate(RouteComparisonRequest r) {
        if(r==null || r.answer()==null || !Days.all().contains(r.day()) || "일".equals(r.day())
                || r.departureMinute()<0 || r.departureMinute()>=1440
                || r.departureMinute()<engine.getDayStartMinutes() || r.departureMinute()>engine.getDayEndMinutes())
            throw new IllegalArgumentException("월~토 시뮬레이션 실행 범위 안의 출발 시각이 필요합니다.");
        if(r.building()==null || campus.getBuilding(r.building().getId())!=r.building()
                || r.origin()==null || r.destination()==null
                || campus.getFloor(r.origin().getId())!=r.origin() || campus.getFloor(r.destination().getId())!=r.destination()
                || r.origin().getBuilding()!=r.building() || r.destination().getBuilding()!=r.building())
            throw new IllegalArgumentException("같은 건물의 등록 출발·도착 층이 필요합니다.");
        if(r.deadlineMinute()!=null && (r.deadlineMinute()<0 || r.deadlineMinute()>=1440))
            throw new IllegalArgumentException("같은 날의 도착 기한을 확인해 주세요.");
        return r;
    }

    RouteComparisonResult compare(RouteComparisonRequest request) {
        RouteComparisonRequest r=validate(request);
        boolean events=engine.usesElevatorEvents();
        if(r.origin()==r.destination()) return new RouteComparisonResult(r,0.0,0.0,0.0,0.0,"",0,"","",events);
        Double stairs=stairs(r), total=null, wait=null, ride=null;
        String id="", reason="두 층에 모두 정차하는 등록 승강기가 없습니다.";
        int unknown=0;
        if(events) {
            CampusElevatorSimulation timeline=engine.getElevatorTimeline(r.day());
            List<GroupElevatorSimulation> groups=new ArrayList<GroupElevatorSimulation>();
            if(timeline!=null) {
                groups.addAll(timeline.getGroupSimulations().values());
                if(groups.isEmpty()) {
                    try { groups.add(timeline.getGroupSimulation()); }
                    catch(IllegalStateException unavailable) { /* 단독 차량 실행의 가상 배차는 미제공 */ }
                }
            }
            boolean failed=false, eligible=false;
            for(GroupElevatorSimulation group:groups) {
                Elevator car=group.getGroup().getMembers().get(0).getElevator();
                if(car.getBuilding()!=r.building() || !car.getStops().contains(r.origin()) || !car.getStops().contains(r.destination()))continue;
                eligible=true;
                try {
                    ElevatorEtaEstimate eta=group.estimateAt(r.departureMinute()*60.0,r.origin(),r.destination(),0);
                    double seconds=eta.getWaitingSeconds()+eta.getRidingSeconds();
                    if(total==null || seconds<total || seconds==total && eta.getElevator().getId().compareTo(id)<0) {
                        total=seconds;wait=eta.getWaitingSeconds();ride=eta.getRidingSeconds();id=eta.getElevator().getId();unknown=eta.getUnknownDestinationCount();
                    }
                } catch(IllegalArgumentException | IllegalStateException unavailable) { failed=true; }
            }
            if(failed || groups.isEmpty()) {
                total=null;wait=null;ride=null;id="";unknown=0;
                reason="관측 상태의 가상 운행 예측을 완료할 수 없어 승강기 시간은 미정입니다.";
            } else if(eligible) reason="";
        } else {
            for(Elevator car:campus.getElevators()) if(car.getBuilding()==r.building()
                    && car.getStops().contains(r.origin()) && car.getStops().contains(r.destination())) {
                double riding=car.distance(r.origin(),r.destination())/car.getSpeed()+car.getDoorSeconds();
                double seconds=car.getWaitSeconds()+riding;
                if(total==null || seconds<total || seconds==total && car.getId().compareTo(id)<0) {
                    total=seconds;wait=car.getWaitSeconds();ride=riding;id=car.getId();
                }
            }
        }
        return new RouteComparisonResult(r,stairs,total,wait,ride,id,unknown,
                stairs==null?"같은 건물 안에서 연결되는 등록 계단 경로가 없습니다.":"",reason,events);
    }

    private Double stairs(RouteComparisonRequest r) {
        campusflow.algorithm.RouteFinder finder=campusflow.algorithm.RouteFinder.withinBuildingOnFoot(campus,r.building(),WALKING_SPEED);
        if(finder.findLinks(r.origin(),r.destination()).isEmpty())return null;
        double seconds=finder.getTravelMinutes(r.origin(),r.destination())*60;
        if(!Double.isFinite(seconds)||seconds<0)throw new IllegalStateException("등록 보행 거리·시간을 확인해 주세요.");
        return seconds;
    }
}
