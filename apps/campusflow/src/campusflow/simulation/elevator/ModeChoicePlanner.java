package campusflow.simulation.elevator;

import campusflow.model.Campus;
import campusflow.model.Elevator;
import campusflow.model.ElevatorLink;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/** 한 그룹·최대 한 번의 승차에 대한 결정론적 사전 선택. 실행 결과나 가변 캐시를 읽지 않는다. */
public final class ModeChoicePlanner {
    public enum Mode { WALK_STAIRS, ELEVATOR }
    interface RidePredictor {
        ElevatorEtaEstimate predict(Floor from, Floor to, double accessSeconds, int accessSteps);
    }

    public static final class Candidate {
        private final Mode mode;
        private final List<Link> route;
        private final double walking, up, down, waiting, riding, cost;
        private final String key;
        private final ElevatorEtaEstimate eta;
        private Candidate(Mode mode, List<Link> route, double walking, double up, double down,
                double waiting, double riding, ModeChoiceSettings settings, String key) {
            this(mode, route, walking, up, down, waiting, riding, settings, key, null);
        }
        private Candidate(Mode mode, List<Link> route, double walking, double up, double down,
                double waiting, double riding, ModeChoiceSettings settings, String key, ElevatorEtaEstimate eta) {
            this.mode = mode;
            this.route = Collections.unmodifiableList(new ArrayList<Link>(route));
            this.walking = walking; this.up = up; this.down = down;
            this.waiting = waiting; this.riding = riding; this.key = key;
            this.eta = eta;
            this.cost = finite(walking + finite(up * settings.getUpWeight())
                    + finite(down * settings.getDownWeight()) + waiting + riding);
        }
        public Mode getMode() { return mode; }
        public List<Link> getRoute() { return route; }
        public double getWalkingSeconds() { return walking; }
        public double getUpStairSeconds() { return up; }
        public double getDownStairSeconds() { return down; }
        public double getExpectedWaitSeconds() { return waiting; }
        public double getExpectedRideSeconds() { return riding; }
        /** 기존 고정 정책은 null. 현재 상태 기반 선택은 예측/근사 근거를 보관한다. */
        public ElevatorEtaEstimate getEtaEstimate() { return eta; }
        /** 초 상당의 선택 비용이며 실제 이동 시간으로 사용할 수 없다. */
        public double getCost() { return cost; }
    }

    public static final class Decision {
        private final Floor origin, destination;
        private final double walkingSpeed;
        private final ModeChoiceSettings settings;
        private final List<Candidate> candidates;
        private final Candidate selected;
        private final String stairsReason, elevatorReason;
        private Decision(Floor origin, Floor destination, double walkingSpeed, ModeChoiceSettings settings,
                List<Candidate> candidates, String stairsReason, String elevatorReason) {
            this.origin = origin; this.destination = destination; this.walkingSpeed = walkingSpeed;
            this.settings = settings;
            this.candidates = Collections.unmodifiableList(new ArrayList<Candidate>(candidates));
            selected = candidates.isEmpty() ? null : candidates.get(0);
            this.stairsReason = stairsReason; this.elevatorReason = elevatorReason;
        }
        public Floor getOrigin() { return origin; }
        public Floor getDestination() { return destination; }
        public double getWalkingSpeed() { return walkingSpeed; }
        public ModeChoiceSettings getSettings() { return settings; }
        /** 수단별 최저 비용 후보를 선택 순서대로 반환한다. */
        public List<Candidate> getCandidates() { return candidates; }
        public boolean isReachable() { return selected != null; }
        public Candidate getSelected() { return selected; }
        public String getExclusionReason(Mode mode) {
            if (mode == null) throw new IllegalArgumentException("이동 수단이 필요합니다.");
            return mode == Mode.WALK_STAIRS ? stairsReason : elevatorReason;
        }
        public String getReason() {
            if (selected == null) return "이용 가능한 경로 없음";
            if (candidates.size() == 1) return "이용 가능한 유일한 수단";
            return candidates.get(0).getCost() == candidates.get(1).getCost()
                    ? "비용 동률: 보행·계단 우선" : "최소 예상 비용";
        }
    }

    private final ElevatorGroup group;
    private final Campus campus;
    private final ModeChoiceSettings settings;
    private final List<Floor> stops;
    private static final Comparator<Candidate> ORDER = new Comparator<Candidate>() {
        public int compare(Candidate a, Candidate b) {
            int cost = Double.compare(a.cost, b.cost);
            if (cost != 0) return cost;
            int mode = a.mode.compareTo(b.mode);
            return mode != 0 ? mode : a.key.compareTo(b.key);
        }
    };

    public ModeChoicePlanner(ElevatorGroup group, ModeChoiceSettings settings) {
        if (group == null || settings == null || !group.getMembers().contains(settings.getPredictionProfile())) {
            throw new IllegalArgumentException("명시적 그룹과 그 그룹에 속한 예측 기준 호기가 필요합니다.");
        }
        this.group = group; this.campus = group.getCampus(); this.settings = settings;
        List<Floor> ordered = new ArrayList<Floor>(settings.getPredictionProfile().getElevator().getStops());
        Collections.sort(ordered, new Comparator<Floor>() {
            public int compare(Floor a, Floor b) { return a.getId().compareTo(b.getId()); }
        });
        stops = Collections.unmodifiableList(ordered);
    }
    public ElevatorGroup getGroup() { return group; }
    public ModeChoiceSettings getSettings() { return settings; }

    public Decision choose(Floor origin, Floor destination, double walkingSpeed) {
        return chooseLive(origin, destination, walkingSpeed, null);
    }

    Decision chooseLive(Floor origin, Floor destination, double walkingSpeed, RidePredictor predictor) {
        if (origin == null || destination == null || campus.getFloor(origin.getId()) != origin
                || campus.getFloor(destination.getId()) != destination
                || !Double.isFinite(walkingSpeed) || walkingSpeed < 0.1) {
            throw new IllegalArgumentException("등록된 출발·도착층과 0.1m/s 이상 유한한 보행 속도가 필요합니다.");
        }
        List<Candidate> candidates = new ArrayList<Candidate>();
        Search stairs = search(origin, walkingSpeed, false);
        List<Link> stairRoute = stairs.route(destination);
        if (stairRoute != null) candidates.add(stairCandidate(origin, stairRoute, walkingSpeed));
        Candidate elevator = null;
        if (origin != destination) {
            Search access = search(origin, walkingSpeed, true);
            Search egress = search(destination, walkingSpeed, true);
            for (Floor from : stops) {
                List<Link> before = access.route(from);
                if (before == null) continue;
                for (Floor to : stops) {
                    if (from == to) continue;
                    List<Link> after = egress.route(to);
                    if (after == null) continue;
                    List<Link> route = new ArrayList<Link>(before);
                    route.add(elevatorLink(from, to));
                    Collections.reverse(after);
                    route.addAll(after);
                    ElevatorEtaEstimate eta = predictor == null ? null
                            : predictor.predict(from, to, access.costs.get(from), before.size());
                    if (predictor != null && eta == null) throw new IllegalStateException("현재 상태 예측 결과가 필요합니다.");
                    Candidate current = new Candidate(Mode.ELEVATOR, route,
                            finite(access.costs.get(from) + egress.costs.get(to)), 0, 0,
                            eta == null ? settings.getExpectedWaitSeconds() : eta.getWaitingSeconds(),
                            eta == null ? estimateRide(from, to) : eta.getRidingSeconds(), settings,
                            from.getId() + "\u0000" + to.getId(), eta);
                    if (elevator == null || ORDER.compare(current, elevator) < 0) elevator = current;
                }
            }
        }
        if (elevator != null) candidates.add(elevator);
        Collections.sort(candidates, ORDER);
        return new Decision(origin, destination, walkingSpeed, settings, candidates,
                stairRoute == null ? "보행·계단으로 연결되지 않음" : "",
                elevator == null ? "선택 그룹의 한 번 승차와 보행 접근·이탈로 연결되지 않음" : "");
    }

    private Candidate stairCandidate(Floor origin, List<Link> route, double speed) {
        double walking = 0, up = 0, down = 0;
        Floor at = origin;
        for (Link link : route) {
            Floor to = link.getOther(at);
            double seconds = seconds(link, speed);
            if (link.getType() == LinkType.WALK) walking = finite(walking + seconds);
            else if (Elevator.level(to) > Elevator.level(at)) up = finite(up + seconds);
            else down = finite(down + seconds);
            at = to;
        }
        return new Candidate(Mode.WALK_STAIRS, route, walking, up, down, 0, 0, settings, "");
    }

    private Link elevatorLink(Floor from, Floor to) {
        Elevator profile = settings.getPredictionProfile().getElevator();
        for (Link link : campus.findLinks(from, to)) {
            if (link instanceof ElevatorLink && ((ElevatorLink) link).getElevator() == profile) return link;
        }
        throw new IllegalArgumentException("예측 기준 호기의 등록 간선이 없습니다.");
    }

    private double estimateRide(Floor from, Floor to) {
        ElevatorGroup.Member profile = settings.getPredictionProfile();
        ElevatorRunSettings run = profile.getSettings();
        double travel = finite(profile.getElevator().distance(from, to) / profile.getElevator().getSpeed());
        if (travel == 0) throw new IllegalArgumentException("양의 층간 주행 시간을 표현할 수 없습니다.");
        return finite(run.getBoardingSeconds() + run.getDoorCloseSeconds() + travel
                + run.getDoorOpenSeconds() + run.getAlightingSeconds());
    }

    private Search search(Floor origin, double speed, boolean walkOnly) {
        Search result = new Search(origin);
        PriorityQueue<Node> queue = new PriorityQueue<Node>(11, new Comparator<Node>() {
            public int compare(Node a, Node b) {
                int cost = Double.compare(a.cost, b.cost);
                return cost != 0 ? cost : a.floor.getId().compareTo(b.floor.getId());
            }
        });
        result.costs.put(origin, 0.0);
        queue.add(new Node(origin, 0));
        while (!queue.isEmpty()) {
            Node node = queue.remove();
            if (node.cost > result.costs.get(node.floor)) continue;
            // Campus의 등록 간선 순서와 노드 ID 순서를 동률 기준으로 고정한다.
            for (Link link : campus.getAdjacentLinks(node.floor)) {
                if (link.getType() == LinkType.ELEVATOR || (walkOnly && link.getType() != LinkType.WALK)) continue;
                Floor to = link.getOther(node.floor);
                double cost = seconds(link, speed);
                if (link.getType() == LinkType.STAIR) {
                    cost = finite(cost * (Elevator.level(to) > Elevator.level(node.floor)
                            ? settings.getUpWeight() : settings.getDownWeight()));
                }
                double total = finite(node.cost + cost);
                Double previous = result.costs.get(to);
                if (previous == null || total < previous) {
                    result.costs.put(to, total); result.previous.put(to, link);
                    queue.add(new Node(to, total));
                }
            }
        }
        return result;
    }
    private static double seconds(Link link, double speed) {
        double seconds = finite(link.getTravelMinutes(speed) * 60.0);
        if (link.getDistance() > 0 && seconds == 0) {
            throw new IllegalArgumentException("양의 이동 시간을 표현할 수 없습니다.");
        }
        return seconds;
    }
    private static double finite(double value) {
        if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("선택 비용·시간이 유한한 범위를 벗어났습니다.");
        return value == 0 ? 0 : value;
    }
    private static final class Node {
        final Floor floor;
        final double cost;
        Node(Floor floor, double cost) { this.floor = floor; this.cost = cost; }
    }
    private static final class Search {
        final Floor origin;
        final Map<Floor, Double> costs = new HashMap<Floor, Double>();
        final Map<Floor, Link> previous = new HashMap<Floor, Link>();
        Search(Floor origin) { this.origin = origin; }
        List<Link> route(Floor destination) {
            if (!costs.containsKey(destination)) return null;
            List<Link> route = new ArrayList<Link>();
            Floor at = destination;
            while (at != origin) {
                Link link = previous.get(at);
                route.add(link); at = link.getOther(at);
            }
            Collections.reverse(route);
            return route;
        }
    }
}
