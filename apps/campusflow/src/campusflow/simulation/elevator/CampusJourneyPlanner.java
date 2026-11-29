package campusflow.simulation.elevator;

import campusflow.algorithm.PedestrianPathFinder;
import campusflow.model.*;
import java.util.*;

/** 등록 그룹·시간표·학교 그래프로 고정 하루 계획을 생성한다. 운영 CSV/기본 상수를 추가하지 않는다. */
public final class CampusJourneyPlanner {
    private final ElevatorNetwork network;
    private final Map<Building, List<ModeChoicePlanner>> planners;
    private final Map<Building, Floor> entrances;
    private final double upWeight, downWeight;
    private final String source;

    public CampusJourneyPlanner(ElevatorNetwork network, List<ModeChoicePlanner> input,
            Map<Building, Floor> entranceOverrides, String source) {
        if (network == null || input == null || input.isEmpty() || entranceOverrides == null
                || source == null || source.trim().isEmpty()) throw new IllegalArgumentException("네트워크·선택기·출입층 지정 목록·근거가 필요합니다.");
        this.network = network; this.source = source.trim();
        Set<String> ids = new HashSet<String>();
        Map<Building, List<ModeChoicePlanner>> byBuilding = new LinkedHashMap<Building, List<ModeChoicePlanner>>();
        ModeChoiceSettings first = null;
        List<ModeChoicePlanner> ordered = new ArrayList<ModeChoicePlanner>(input);
        for (ModeChoicePlanner planner : ordered) {
            if (planner == null || network.getGroups().get(planner.getGroup().getId()) != planner.getGroup()
                    || !ids.add(planner.getGroup().getId())) throw new IllegalArgumentException("중복 없는 등록 그룹별 선택기가 필요합니다.");
            ModeChoiceSettings settings = planner.getSettings();
            if (first == null) first = settings;
            if (settings.getUpWeight() != first.getUpWeight() || settings.getDownWeight() != first.getDownWeight()) {
                throw new IllegalArgumentException("그룹 간 비교와 계단 대체 경로는 같은 방향 가중치를 사용해야 합니다.");
            }
        }
        if (ids.size() != network.getGroups().size()) throw new IllegalArgumentException("모든 등록 그룹의 선택 설정을 명시하세요.");
        upWeight = first.getUpWeight(); downWeight = first.getDownWeight();
        Collections.sort(ordered, new Comparator<ModeChoicePlanner>() {
            public int compare(ModeChoicePlanner a, ModeChoicePlanner b) { return a.getGroup().getId().compareTo(b.getGroup().getId()); }
        });
        for (ModeChoicePlanner planner : ordered) {
            Building building = planner.getGroup().getMembers().get(0).getElevator().getBuilding();
            if (!byBuilding.containsKey(building)) byBuilding.put(building, new ArrayList<ModeChoicePlanner>());
            byBuilding.get(building).add(planner);
        }
        Map<Building, List<ModeChoicePlanner>> frozen = new LinkedHashMap<Building, List<ModeChoicePlanner>>();
        for (Map.Entry<Building, List<ModeChoicePlanner>> entry : byBuilding.entrySet()) {
            frozen.put(entry.getKey(), Collections.unmodifiableList(entry.getValue()));
        }
        planners = Collections.unmodifiableMap(frozen);
        Map<Building, Set<Floor>> candidates = new HashMap<Building, Set<Floor>>();
        for (Link link : network.getCampus().getLinks()) {
            if (link.getType() != LinkType.WALK || link.getFrom().getBuilding() == link.getTo().getBuilding()) continue;
            for (Floor floor : Arrays.asList(link.getFrom(), link.getTo())) {
                if (!candidates.containsKey(floor.getBuilding())) candidates.put(floor.getBuilding(), new HashSet<Floor>());
                candidates.get(floor.getBuilding()).add(floor);
            }
        }
        Map<Building, Floor> selected = new HashMap<Building, Floor>();
        for (Map.Entry<Building, Set<Floor>> entry : candidates.entrySet()) {
            if (entry.getValue().size() == 1) selected.put(entry.getKey(), entry.getValue().iterator().next());
        }
        for (Map.Entry<Building, Floor> entry : entranceOverrides.entrySet()) {
            Building building = entry.getKey(); Floor floor = entry.getValue();
            if (building == null || floor == null || floor.getBuilding() != building
                    || network.getCampus().getFloor(floor.getId()) != floor) throw new IllegalArgumentException("출입층은 해당 건물의 등록 객체여야 합니다.");
            selected.put(building, floor);
        }
        entrances = Collections.unmodifiableMap(selected);
    }
    public String getSource() { return source; }
    public Map<Building, Floor> getEntrances() { return entrances; }

    /** 기존 경로/출발 검증을 재사용하되 선택 구간을 실행 시점까지 보존한다. */
    public List<LiveJourneyPlan> createLivePlans(List<Student> students, String day, double departureLeadSeconds) {
        List<LiveJourneyPlan> result = new ArrayList<LiveJourneyPlan>();
        for (SegmentedJourneyPlan plan : createPlans(students, day, departureLeadSeconds)) {
            result.add(new LiveJourneyPlan(network, plan));
        }
        return Collections.unmodifiableList(result);
    }

    /** 출발 여유는 명시적 초 단위 입력. 실제 하차 지연/직전 수업 종료는 기존 엔진이 반영한다. */
    public List<SegmentedJourneyPlan> createPlans(List<Student> students, String day, double departureLeadSeconds) {
        if (students == null || day == null || day.trim().isEmpty() || !Double.isFinite(departureLeadSeconds)
                || departureLeadSeconds < 0) throw new IllegalArgumentException("학생·요일·유한한 0 이상 출발 여유를 입력하세요.");
        List<SegmentedJourneyPlan> results = new ArrayList<SegmentedJourneyPlan>();
        Set<String> ids = new HashSet<String>();
        Map<String, List<Link>> paths = new HashMap<String, List<Link>>();
        for (Student student : students) {
            if (student == null || student.getStudentId() == null || !ids.add(student.getStudentId().trim())) {
                throw new IllegalArgumentException("학생과 중복 없는 식별자가 필요합니다.");
            }
            Floor from = student.getStartFloor();
            List<SegmentedJourneyPlan.Visit> visits = new ArrayList<SegmentedJourneyPlan.Visit>();
            double previousEnd = network.getStartSeconds();
            for (Schedule schedule : student.getTimeTable().getSchedules()) {
                if (!day.equals(schedule.getDay())) continue;
                Floor to = schedule.getFloor();
                if (from == null || to == null) throw new IllegalArgumentException("출발층과 수업층이 필요합니다.");
                List<SegmentedJourneyPlan.Leg> legs = new ArrayList<SegmentedJourneyPlan.Leg>();
                if (from.getBuilding() == to.getBuilding()) vertical(legs, from, to, student.getWalkingSpeed(), paths);
                else {
                    Floor exit = entrance(from.getBuilding()), enter = entrance(to.getBuilding());
                    vertical(legs, from, exit, student.getWalkingSpeed(), paths);
                    legs.add(SegmentedJourneyPlan.Leg.walk(enter, path(exit, enter, student.getWalkingSpeed(), true, paths)));
                    vertical(legs, enter, to, student.getWalkingSpeed(), paths);
                }
                double departure = Math.max(network.getStartSeconds(),
                        Math.max(previousEnd, schedule.getStartMinutes() * 60.0 - departureLeadSeconds));
                visits.add(new SegmentedJourneyPlan.Visit(departure, legs));
                from = to; previousEnd = schedule.getEndMinutes() * 60.0;
            }
            results.add(new SegmentedJourneyPlan(network, student, day, visits));
        }
        return Collections.unmodifiableList(results);
    }
    private Floor entrance(Building building) {
        Floor floor = entrances.get(building);
        if (floor == null) throw new IllegalArgumentException("출입층이 없거나 여러 후보가 있습니다. 명시적으로 지정하세요: " + building.getName());
        return floor;
    }
    private void vertical(List<SegmentedJourneyPlan.Leg> legs, Floor from, Floor to, double speed, Map<String, List<Link>> paths) {
        if (from == to) return;
        List<ModeChoicePlanner> options = planners.get(from.getBuilding());
        if (options != null) legs.add(SegmentedJourneyPlan.Leg.choices(to, options));
        else legs.add(SegmentedJourneyPlan.Leg.pedestrian(to, path(from, to, speed, false, paths)));
    }
    private List<Link> path(Floor from, Floor to, double speed, boolean walkOnly, Map<String, List<Link>> paths) {
        String key = from.getId().length() + ":" + from.getId() + ":" + to.getId().length() + ":" + to.getId() + ":" + speed + ":" + walkOnly;
        if (!paths.containsKey(key)) {
            List<Link> route = PedestrianPathFinder.find(network.getCampus(), from, to, speed, upWeight, downWeight, walkOnly);
            if (route == null) throw new IllegalArgumentException("연결 가능한 경로가 없습니다: " + from.getId() + " → " + to.getId());
            paths.put(key, route);
        }
        return paths.get(key);
    }
}
