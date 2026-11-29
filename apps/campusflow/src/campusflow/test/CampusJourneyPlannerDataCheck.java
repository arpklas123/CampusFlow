package campusflow.test;

import campusflow.io.DataLoader;
import campusflow.io.ElevatorLoader;
import campusflow.io.ElevatorAreaLoader;
import campusflow.io.WalkScenarioLoader;
import campusflow.simulation.WalkMetrics;
import campusflow.model.*;
import campusflow.simulation.elevator.*;
import java.io.File;
import java.io.PrintStream;
import java.util.*;

/** 실제 CSV 객체 연결 검사. 그룹·시간·선호는 검증용 합성값이며 운영 설정을 변경하지 않는다. */
public final class CampusJourneyPlannerDataCheck {
    public static void main(String[] args) throws Exception {
        PrintStream out = new PrintStream(System.out, true, "UTF-8");
        if (args.length > 2) throw new IllegalArgumentException("사용법: [보행 시나리오 CSV] [면적 시나리오 CSV]");
        DataLoader.CampusData data = new DataLoader().load(new File(DataLoader.DEFAULT_DIRECTORY));
        Campus campus = data.getCampus();
        new ElevatorLoader().load(new File(ElevatorLoader.DEFAULT_FILE), campus);
        Map<Elevator, ElevatorAreaProfile> areas = args.length < 2 ? null
                : new ElevatorAreaLoader().load(new File(args[1]), campus);
        Map<String, List<Elevator>> buckets = new TreeMap<String, List<Elevator>>();
        for (Elevator car : campus.getElevators()) {
            List<String> stops = new ArrayList<String>();
            for (Floor floor : car.getStops()) stops.add(floor.getId());
            Collections.sort(stops);
            String key = car.getBuilding().getId() + ":" + stops;
            if (!buckets.containsKey(key)) buckets.put(key, new ArrayList<Elevator>());
            buckets.get(key).add(car);
        }
        List<ElevatorGroup> groups = new ArrayList<ElevatorGroup>();
        List<ModeChoicePlanner> choices = new ArrayList<ModeChoicePlanner>();
        for (List<Elevator> cars : buckets.values()) {
            List<ElevatorGroup.Member> members = new ArrayList<ElevatorGroup.Member>();
            for (Elevator car : cars) {
                Floor initial = campus.getFloor(car.getBuilding().getName() + "-1F");
                if (!car.getStops().contains(initial)) throw new IllegalStateException("검증 초기층 없음");
                members.add(new ElevatorGroup.Member(car, new ElevatorRunSettings(initial, 0, 1, 1, 1, 1,
                        "검증 전용 합성 서비스: 각 1초", areas == null ? null : ElevatorAreaLimit.fromProfile(areas.get(car)))));
            }
            ElevatorGroup group = new ElevatorGroup(campus, "검증-" + groups.size(), members,
                    "동일 stop 집합의 소프트웨어 호환성 검사. 실제 제어 그룹 미확인");
            groups.add(group);
            choices.add(new ModeChoicePlanner(group, new ModeChoiceSettings(1, 1, 30, members.get(0),
                    "검증 전용 비용: 상하행1/예상대기30. 운영 기본값 아님")));
        }
        ElevatorNetwork network = new ElevatorNetwork(campus, groups, "검증 전용 가상 그룹망");
        CampusJourneyPlanner planner = new CampusJourneyPlanner(network, choices, Collections.<Building, Floor>emptyMap(),
                "CSV 그래프/시간표 자동 연결 검사");
        WalkScenario walk = args.length == 0 ? null
                : new WalkScenarioLoader().load(new File(args[0]), campus);
        int total = 0, rides = 0, samples = 0;
        out.println(walk == null ? "자유 보행 검증" : "보행 처리율 연결 검증: " + walk.getName());
        out.println("학생 " + data.getStudents().size() + "명 · 활성 호기 " + campus.getElevators().size() + "대 · 가상 그룹 " + groups.size() + "개");
        if (areas != null) {
            out.println("명시적 호기별 면적 시나리오: " + args[1]);
            for (ElevatorGroup group : groups) for (ElevatorGroup.Member member : group.getMembers()) {
                Elevator car = member.getElevator();
                ElevatorAreaLimit area = member.getSettings().getAreaLimit();
                out.println(car.getId() + " · 면적 " + area.getUsableAreaSquareMeters() + "㎡ · 1인 "
                        + area.getPassengerAreaSquareMeters() + "㎡ · 순간 상한 " + area.getMaxOccupancyRatio()
                        + " · 등록 " + car.getCapacity() + "명 → 유효 " + member.getSettings().boardingCapacityFor(car) + "명");
                out.println("  근거: " + area.getSource());
            }
        }
        for (String day : Days.all()) {
            long started = System.currentTimeMillis();
            List<CampusJourneyPlan> plans = new ArrayList<CampusJourneyPlan>();
            for (SegmentedJourneyPlan result : planner.createPlans(data.getStudents(), day, 600)) plans.add(result.getPlan());
            CampusElevatorSimulation sim = walk == null ? new CampusElevatorSimulation(network, day, plans)
                    : new CampusElevatorSimulation(network, walk, day, plans);
            int completed = 0, expected = 0;
            double lastArrival = 86400;
            for (CampusJourneyPlan plan : plans) expected += plan.getVisits().size();
            for (List<CampusElevatorSimulation.Journey> journeys : sim.getJourneys().values()) {
                completed += journeys.size();
                for (CampusElevatorSimulation.Journey journey : journeys) {
                    lastArrival = Math.max(lastArrival, journey.getArrivalSeconds());
                    for (CampusElevatorSimulation.Step step : journey.getSteps()) if (step.getRide() != null) rides++;
                }
            }
            if (completed != expected) throw new AssertionError("수업 이동 누락");
            for (double time = 0; time <= lastArrival + 300; time += 300) {
                List<CampusElevatorSimulation.TravelerSnapshot> snapshots = sim.snapshotAtSeconds(time);
                if (snapshots.size() != plans.size()) throw new AssertionError("학생 수 불일치");
                Map<Elevator, int[]> counts = new HashMap<Elevator, int[]>();
                Map<Link, int[]> walkCounts = new HashMap<Link, int[]>();
                for (CampusElevatorSimulation.TravelerSnapshot student : snapshots) {
                    Link currentLink = student.getLink();
                    if (walk != null && currentLink != null && currentLink.getType() == LinkType.WALK) {
                        if (!walkCounts.containsKey(currentLink)) walkCounts.put(currentLink, new int[3]);
                        int[] value = walkCounts.get(currentLink);
                        if (student.getMovement() == CampusElevatorSimulation.Movement.WALKING) value[0]++;
                        if (student.getMovement() == CampusElevatorSimulation.Movement.WALK_QUEUE) {
                            value[student.getFloor() == currentLink.getFrom() ? 1 : 2]++;
                        }
                    }
                    if (!(student.getLink() instanceof ElevatorLink)) continue;
                    Elevator car = ((ElevatorLink) student.getLink()).getElevator();
                    if (!counts.containsKey(car)) counts.put(car, new int[2]);
                    if (student.getMovement() == CampusElevatorSimulation.Movement.ELEVATOR_QUEUE) counts.get(car)[0]++;
                    if (student.getMovement() == CampusElevatorSimulation.Movement.ELEVATOR_RIDING) counts.get(car)[1]++;
                }
                for (GroupElevatorSimulation group : sim.getGroupSimulations().values()) {
                    for (SingleCarSimulation car : group.getCars().values()) {
                        int[] count = counts.get(car.getElevator());
                        if (count == null) count = new int[2];
                        ElevatorCarSnapshot snapshot = car.snapshotAtSeconds(time);
                        if (count[0] != snapshot.getQueuedCount() || count[1] != snapshot.getOnboardCount()
                                || count[1] > car.getBoardingCapacity()) throw new AssertionError("차량 큐/객실/유효 정원 불일치");
                        if (areas != null && (snapshot.getAreaLimit() == null
                                || !Double.isFinite(snapshot.getAreaOccupancyRatio())
                                || snapshot.getAreaOccupancyRatio() > snapshot.getAreaLimit().getMaxOccupancyRatio())) {
                            throw new AssertionError("호기별 면적 설정/점유 상한 불일치");
                        }
                    }
                }
                if (walk != null) {
                    for (Map.Entry<Link, WalkMetrics> entry : sim.getWalkMetricsAtSeconds(time).entrySet()) {
                        int[] value = walkCounts.get(entry.getKey());
                        if (value == null) value = new int[3];
                        WalkMetrics metrics = entry.getValue();
                        if (value[1] != metrics.queuedFrom || value[2] != metrics.queuedTo) throw new AssertionError("보행 대기 집계 불일치");
                        if (metrics.width > 0 && entry.getKey().getDistance() > 0
                                && Math.abs(value[0]/(metrics.width*entry.getKey().getDistance())-metrics.density)>1e-12) {
                            throw new AssertionError("보행 이동 집계 불일치");
                        }
                    }
                }
                samples++;
            }
            total += completed;
            out.println(day + " · 수업 이동 " + completed + "/" + expected + " · " + (System.currentTimeMillis() - started) + "ms");
        }
        out.println("전체 완료 " + total + " · 승차 " + rides + " · 검사 시점 " + samples + " · 인원 보존 통과");
    }
}
