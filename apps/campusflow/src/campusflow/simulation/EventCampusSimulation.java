package campusflow.simulation;

import campusflow.model.*;
import campusflow.simulation.elevator.*;
import java.util.*;

/** 새 사건 운행을 기존 화면 집계로 변환한다. 생성 후 모든 요일/차량 기록은 읽기 전용이다. */
final class EventCampusSimulation {
    private final Campus campus;
    private final Map<String, CampusElevatorSimulation> days;
    private final Map<String, Student> students;
    private final String label;
    private final int startMinutes, endMinutes;

    EventCampusSimulation(Campus campus, List<Student> input, WalkScenario walk,
            List<ElevatorEventProfile> profiles, Map<Elevator, ElevatorAreaProfile> areas) {
        if (walk == null || profiles == null || profiles.isEmpty() || areas == null) {
            throw new IllegalArgumentException("보행·호기별 운행·면적 입력이 필요합니다.");
        }
        this.campus = campus;
        Map<String, List<ElevatorEventProfile>> buckets = new TreeMap<String, List<ElevatorEventProfile>>();
        Set<Elevator> seen = new HashSet<Elevator>();
        ElevatorEventProfile first = profiles.get(0);
        if (first == null) throw new IllegalArgumentException("빈 호기 실행 입력은 허용하지 않습니다.");
        for (ElevatorEventProfile profile : profiles) {
            if (profile == null || !campus.getElevators().contains(profile.elevator) || !seen.add(profile.elevator)
                    || profile.departureLeadSeconds != first.departureLeadSeconds
                    || profile.upWeight != first.upWeight || profile.downWeight != first.downWeight) {
                throw new IllegalArgumentException("등록 호기별 입력과 공통 계단 가중치/출발 여유를 확인하세요.");
            }
            if (!buckets.containsKey(profile.groupId)) buckets.put(profile.groupId, new ArrayList<ElevatorEventProfile>());
            buckets.get(profile.groupId).add(profile);
        }
        if (seen.size() != campus.getElevators().size() || areas.size() != seen.size() || !areas.keySet().equals(seen)) {
            throw new IllegalArgumentException("모든 활성 호기에 대응하는 운행/면적 입력이 필요합니다.");
        }
        List<ElevatorGroup> groups = new ArrayList<ElevatorGroup>();
        List<ModeChoicePlanner> choices = new ArrayList<ModeChoicePlanner>();
        for (Map.Entry<String, List<ElevatorEventProfile>> entry : buckets.entrySet()) {
            List<ElevatorGroup.Member> members = new ArrayList<ElevatorGroup.Member>();
            ElevatorEventProfile base = entry.getValue().get(0);
            for (ElevatorEventProfile p : entry.getValue()) {
                if (p.expectedWaitSeconds != base.expectedWaitSeconds) throw new IllegalArgumentException("그룹 예상 대기는 같아야 합니다.");
                members.add(new ElevatorGroup.Member(p.elevator, new ElevatorRunSettings(p.initialFloor, p.startSeconds,
                        p.openSeconds, p.closeSeconds, p.boardingSeconds, p.alightingSeconds, p.source,
                        ElevatorAreaLimit.fromProfile(areas.get(p.elevator)))));
            }
            ElevatorGroup group = new ElevatorGroup(campus, entry.getKey(), members, base.source);
            groups.add(group);
            choices.add(new ModeChoicePlanner(group, new ModeChoiceSettings(base.upWeight, base.downWeight,
                    base.expectedWaitSeconds, group.getMembers().get(0), base.source)));
        }
        ElevatorNetwork network = new ElevatorNetwork(campus, groups, "명시적 가상 사건 운행 입력");
        CampusJourneyPlanner planner = new CampusJourneyPlanner(network, choices, Collections.<Building, Floor>emptyMap(), network.getSource());
        Map<String, Student> byId = new LinkedHashMap<String, Student>();
        for (Student student : input) {
            if (student == null || byId.put(student.getStudentId(), student) != null) throw new IllegalArgumentException("중복 없는 학생이 필요합니다.");
        }
        students = Collections.unmodifiableMap(byId);
        Map<String, CampusElevatorSimulation> completed = new LinkedHashMap<String, CampusElevatorSimulation>();
        double earliest = Double.POSITIVE_INFINITY, latest = Double.NEGATIVE_INFINITY;
        List<String> names = new ArrayList<String>(Days.all()); names.add("일");
        for (String day : names) {
            List<CampusJourneyPlan> plans = new ArrayList<CampusJourneyPlan>();
            for (SegmentedJourneyPlan plan : planner.createPlans(input, day, first.departureLeadSeconds)) plans.add(plan.getPlan());
            CampusElevatorSimulation simulation = new CampusElevatorSimulation(network, walk, day, plans);
            completed.put(day, simulation);
            for (List<CampusElevatorSimulation.Journey> journeys : simulation.getJourneys().values()) {
                for (CampusElevatorSimulation.Journey journey : journeys) {
                    earliest = Math.min(earliest, journey.getDepartureSeconds());
                    latest = Math.max(latest, Math.max(journey.getArrivalSeconds(), journey.getSchedule().getEndMinutes() * 60.0));
                }
            }
        }
        days = Collections.unmodifiableMap(completed);
        startMinutes = Double.isFinite(earliest) ? (int) Math.floor(earliest / 60) : 540;
        endMinutes = Double.isFinite(latest) ? (int) Math.ceil(latest / 60) : 1080;
        label = "가상 사건 운행 · 호기별 면적 제한 · " + walk.getName();
    }

    int start() { return startMinutes; }
    int end() { return endMinutes; }
    CampusElevatorSimulation timeline(String day) {
        CampusElevatorSimulation simulation = days.get(day);
        if (simulation == null) throw new IllegalArgumentException("등록된 요일이 필요합니다.");
        return simulation;
    }

    SimulationSnapshot snapshot(String day, int minute) {
        return snapshotSeconds(day, minute * 60.0);
    }

    SimulationSnapshot snapshotSeconds(String day, double seconds) {
        if (!Double.isFinite(seconds) || seconds < 0 || seconds / 60 > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("조회 시각은 표현 가능한 유한한 0 이상 초여야 합니다.");
        }
        CampusElevatorSimulation simulation = timeline(day);
        Occupancy occupancy = new Occupancy();
        int inClass = 0, moving = 0, waiting = 0;
        List<String> logs = new ArrayList<String>();
        Map<String, Integer> flows = new LinkedHashMap<String, Integer>();
        for (CampusElevatorSimulation.TravelerSnapshot traveler : simulation.snapshotAtSeconds(seconds)) {
            if (traveler.getState() == CampusElevatorSimulation.State.UNACCOUNTED) continue;
            if (traveler.getState() == CampusElevatorSimulation.State.MOVING) {
                moving++;
                boolean queued = traveler.getMovement() == CampusElevatorSimulation.Movement.WALK_QUEUE
                        || traveler.getMovement() == CampusElevatorSimulation.Movement.ELEVATOR_QUEUE;
                if (queued) occupancy.addQueuedFor(traveler.getLink(), traveler.getFloor(), 1);
                else occupancy.addToLink(traveler.getLink(), 1);
                for (CampusElevatorSimulation.Journey journey : simulation.getJourneys().get(traveler.getStudentId())) {
                    if (seconds < journey.getDepartureSeconds() || seconds >= journey.getArrivalSeconds()) continue;
                    String key = journey.getOrigin().getBuilding().getName() + "|" + journey.getSchedule().getFloor().getBuilding().getName();
                    Integer count = flows.get(key); flows.put(key, count == null ? 1 : count + 1);
                    if (logs.size() < 50) logs.add(students.get(traveler.getStudentId()).getName() + ": "
                            + journey.getSchedule().getSubject() + " → " + journey.getSchedule().getFloor().getId());
                    break;
                }
            } else {
                occupancy.addToFloor(traveler.getFloor(), 1);
                if (traveler.getState() == CampusElevatorSimulation.State.IN_CLASS) inClass++; else waiting++;
            }
        }
        Map<Elevator, ElevatorCarSnapshot> cars = new LinkedHashMap<Elevator, ElevatorCarSnapshot>();
        for (GroupElevatorSimulation group : simulation.getGroupSimulations().values()) {
            for (SingleCarSimulation car : group.getCars().values()) cars.put(car.getElevator(), car.snapshotAtSeconds(seconds));
        }
        Map<Link, WalkMetrics> metrics = simulation.getWalkMetricsAtSeconds(seconds);
        List<Link> bottlenecks = new CongestionAnalyzer().findBottlenecks(campus.getLinks(), occupancy);
        for (Map.Entry<Link, WalkMetrics> entry : metrics.entrySet()) {
            if ((entry.getValue().queued > 0 || entry.getValue().getRatio() > 1) && !bottlenecks.contains(entry.getKey())) {
                bottlenecks.add(entry.getKey());
            }
        }
        return new SimulationSnapshot(day, seconds, occupancy, bottlenecks,
                logs, inClass, moving, waiting, flows, metrics, label, cars);
    }
}
