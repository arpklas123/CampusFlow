package campusflow;

import campusflow.io.Json;

import campusflow.io.DataLoader;
import campusflow.io.WalkScenarioLoader;
import campusflow.io.ElevatorLoader;
import campusflow.io.ElevatorAreaLoader;
import campusflow.io.ElevatorEventLoader;
import campusflow.simulation.elevator.ElevatorCarSnapshot;
import campusflow.simulation.WalkMetrics;
import campusflow.io.DataLoader.CampusData;
import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.CampusLayout;
import campusflow.model.Days;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.Schedule;
import campusflow.model.Elevator;
import campusflow.simulation.Occupancy;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.SimulationSnapshot;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 화면 설계 목업이 쓸 시뮬레이션 데이터를 JSON으로 내보낸다.
 *
 * 목업이 자체 모델로 수치를 따로 계산하면 엔진과 어긋난다. 실제로 어긋났었다.
 * 그래서 엔진이 직접 계산한 값을 내보내고 목업은 그리기만 한다.
 *
 * <pre>java -cp out campusflow.Export [출력경로]</pre>
 *
 * 하루를 1분 단위로 훑는다. 층 인원은 교시 경계에서만 바뀌므로 값이 변할 때만 기록하고,
 * 간선 인원은 이동이 있는 순간에만 기록한다. 덕분에 810분 × 6일을 담아도 파일이 작다.
 */
public class Export {
    private static final String DEFAULT_OUTPUT = "build/simdata.json";

    public static void main(String[] args) throws IOException {
        boolean events = args.length > 0 && "--elevator-events".equals(args[0]);
        int offset = events ? 1 : 0;
        File output = new File(args.length > offset ? args[offset] : DEFAULT_OUTPUT);
        CampusData data = new DataLoader().load(new File(DataLoader.DEFAULT_DIRECTORY));
        Campus campus = data.getCampus();
        new ElevatorLoader().load(new File(args.length > offset + 2 ? args[offset + 2]
                : ElevatorLoader.DEFAULT_FILE), campus);
        campusflow.model.WalkScenario scenario = new WalkScenarioLoader().load(new File(args.length > offset + 1 ? args[offset + 1]
                        : WalkScenarioLoader.DEFAULT_FILE), campus);
        SimulationEngine engine = events ? new SimulationEngine(campus, data.getStudents(), scenario,
                new ElevatorEventLoader().load(new File(args.length > offset + 3 ? args[offset + 3]
                        : ElevatorEventLoader.DEFAULT_FILE), campus),
                new ElevatorAreaLoader().load(new File(args.length > offset + 4 ? args[offset + 4]
                        : "data/elevator_area_scenario.csv"), campus)) : new SimulationEngine(campus, data.getStudents(), scenario);

        List<Floor> floors = campus.getFloors();
        List<Link> links = campus.getLinks();
        Map<Floor, Integer> floorIndex = new HashMap<Floor, Integer>();
        for (int i = 0; i < floors.size(); i++) {
            floorIndex.put(floors.get(i), i);
        }
        List<Building> buildings = campus.getBuildings();
        Map<String, Integer> buildingIndex = new HashMap<String, Integer>();
        for (int i = 0; i < buildings.size(); i++) {
            buildingIndex.put(buildings.get(i).getName(), i);
        }

        StringBuilder json = new StringBuilder(1 << 20);
        json.append("{");
        appendFloors(json, floors, floorIndex);
        appendBuildings(json, buildings, floorIndex);
        appendLinks(json, links, floorIndex);
        appendElevators(json, campus, floorIndex);
        appendLayout(json, data.getLayout(), campus, links);
        SimulationSnapshot empty = engine.snapshotAt("일", 0);
        json.append(",\"scenario\":").append(Json.quote(empty.getScenarioLabel()));
        json.append(",\"walkProfiles\":{");
        boolean firstProfile = true;
        for (int i = 0; i < links.size(); i++) {
            WalkMetrics metrics = empty.getWalkMetrics(links.get(i));
            if (metrics == null) continue;
            if (!firstProfile) json.append(",");
            firstProfile = false;
            json.append(Json.quote(String.valueOf(i))).append(":[").append(metrics.width)
                    .append(",").append(metrics.capacity).append(",").append(Json.quote(metrics.source)).append("]");
        }
        json.append("}");

        json.append(",\"dayStart\":").append(engine.getDayStartMinutes());
        json.append(",\"dayEnd\":").append(engine.getDayEndMinutes());
        json.append(",\"days\":[");
        for (int i = 0; i < Days.all().size(); i++) {
            if (i > 0) json.append(",");
            json.append(Json.quote(Days.all().get(i)));
        }
        json.append("]");

        appendFrames(json, engine, campus, floors, links, floorIndex, buildingIndex);
        json.append("}");

        File parent = output.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("출력 폴더를 만들 수 없습니다: " + parent.getPath());
        }
        BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(output), StandardCharsets.UTF_8));
        try {
            writer.write(json.toString());
        } finally {
            writer.close();
        }
        System.out.println(output.getPath() + "  " + (json.length() / 1024) + " KB");
    }

    private static void appendFloors(StringBuilder json, List<Floor> floors,
                                     Map<Floor, Integer> index) {
        json.append("\"floors\":[");
        for (int i = 0; i < floors.size(); i++) {
            Floor floor = floors.get(i);
            if (i > 0) json.append(",");
            json.append("{\"id\":").append(Json.quote(floor.getId()))
                    .append(",\"lecture\":").append(floor.getBuilding().isLecture())
                    .append(",\"b\":").append(Json.quote(floor.getBuilding().getName()))
                    .append(",\"f\":").append(Json.quote(floor.getLabel()))
                    .append(",\"cap\":").append(floor.getCapacity())
                    .append(",\"rooms\":").append(floor.getRoomCount()).append("}");
        }
        json.append("]");
    }

    private static void appendBuildings(StringBuilder json, List<Building> buildings,
                                        Map<Floor, Integer> index) {
        json.append(",\"buildings\":[");
        for (int i = 0; i < buildings.size(); i++) {
            Building building = buildings.get(i);
            if (i > 0) json.append(",");
            json.append("{\"n\":").append(Json.quote(building.getName()))
                    .append(",\"k\":").append(Json.quote(building.getKind().name()))
                    .append(",\"cap\":").append(building.getCapacity()).append(",\"fl\":[");
            List<Floor> own = building.getFloors();
            for (int j = 0; j < own.size(); j++) {
                if (j > 0) json.append(",");
                json.append(index.get(own.get(j)));
            }
            json.append("]}");
        }
        json.append("]");
    }

    private static void appendLinks(StringBuilder json, List<Link> links,
                                    Map<Floor, Integer> index) {
        json.append(",\"links\":[");
        for (int i = 0; i < links.size(); i++) {
            Link link = links.get(i);
            if (i > 0) json.append(",");
            json.append("{\"a\":").append(index.get(link.getFrom()))
                    .append(",\"b\":").append(index.get(link.getTo()))
                    .append(",\"cap\":").append(link.getCapacity())
                    .append(",\"distance\":").append(link.getDistance())
                    .append(",\"t\":").append(Json.quote(link.getType().name())).append("}");
        }
        json.append("]");
    }

    private static void appendElevators(StringBuilder json, Campus campus, Map<Floor, Integer> index) {
        json.append(",\"elevators\":[");
        boolean first = true;
        for (Elevator elevator : campus.getElevators()) {
            if (!first) json.append(",");
            first = false;
            json.append("{\"id\":").append(Json.quote(elevator.getId()))
                    .append(",\"building\":").append(Json.quote(elevator.getBuilding().getName()))
                    .append(",\"capacity\":").append(elevator.getCapacity())
                    .append(",\"speed\":").append(elevator.getSpeed())
                    .append(",\"floorHeight\":").append(elevator.getFloorHeight())
                    .append(",\"waitSeconds\":").append(elevator.getWaitSeconds())
                    .append(",\"doorSeconds\":").append(elevator.getDoorSeconds())
                    .append(",\"source\":").append(Json.quote(elevator.getSource()))
                    .append(",\"stops\":[");
            for (int i = 0; i < elevator.getStops().size(); i++) {
                if (i > 0) json.append(",");
                json.append(index.get(elevator.getStops().get(i)));
            }
            json.append("]}");
        }
        json.append("]");
    }

    private static void appendLayout(StringBuilder json, CampusLayout layout,
                                     Campus campus, List<Link> links) {
        json.append(",\"layout\":{\"places\":[");
        boolean first = true;
        for (CampusLayout.Place place : layout.getPlaces()) {
            if (!first) json.append(",");
            first = false;
            json.append("{\"n\":").append(Json.quote(place.getName()))
                    .append(",\"label\":").append(Json.quote(place.getDisplayName()))
                    .append(",\"k\":").append(Json.quote(place.getKind().name()))
                    .append(",\"d\":").append(Json.quote(place.getBuildingName()))
                    .append(",\"p\":[").append(place.getX()).append(",")
                    .append(place.getY()).append("]}");
        }
        json.append("],\"walks\":[");
        first = true;
        for (CampusLayout.Walk walk : layout.getWalks()) {
            String a = walk.getFrom().isLecture() ? walk.getFrom().getBuildingName() : walk.getFrom().getName();
            String b = walk.getTo().isLecture() ? walk.getTo().getBuildingName() : walk.getTo().getName();
            Link link = campus.findLink(layout.resolveWalkFloor(campus, walk.getFrom()),
                    layout.resolveWalkFloor(campus, walk.getTo()), LinkType.WALK);
            if (link == null) throw new IllegalArgumentException("지도와 엔진의 보행로가 다릅니다: " + a + " - " + b);
            if (!first) json.append(",");
            first = false;
            json.append("{\"a\":").append(Json.quote(walk.getFrom().getName()))
                    .append(",\"b\":").append(Json.quote(walk.getTo().getName()))
                    .append(",\"link\":").append(links.indexOf(link)).append(",\"points\":[");
            boolean firstPoint = true;
            for (CampusLayout.Position point : walk.getPoints()) {
                if (!firstPoint) json.append(",");
                firstPoint = false;
                json.append("[").append(point.getX()).append(",").append(point.getY()).append("]");
            }
            json.append("]}");
        }
        json.append("]}");
    }

    /**
     * 요일별 프레임. 층 인원은 바뀔 때만, 간선 인원과 이동 흐름은 있을 때만 기록한다.
     */
    private static void appendFrames(StringBuilder json, SimulationEngine engine, Campus campus,
                                     List<Floor> floors, List<Link> links,
                                     Map<Floor, Integer> floorIndex,
                                     Map<String, Integer> buildingIndex) {
        json.append(",\"frames\":{");
        boolean firstDay = true;
        for (String day : Days.all()) {
            if (!firstDay) json.append(",");
            firstDay = false;
            json.append(Json.quote(day)).append(":{");

            StringBuilder occ = new StringBuilder();
            StringBuilder move = new StringBuilder();
            StringBuilder flow = new StringBuilder();
            StringBuilder stat = new StringBuilder();
            StringBuilder walk = new StringBuilder();
            StringBuilder elevatorFrames = new StringBuilder();
            StringBuilder carFrames = new StringBuilder();
            int[] previousFloorCounts = null;

            for (int minute = engine.getDayStartMinutes(); minute <= engine.getDayEndMinutes(); minute++) {
                SimulationSnapshot snapshot = engine.snapshotAt(day, minute);
                Occupancy occupancy = snapshot.getOccupancy();
                if (!snapshot.getElevatorStates().isEmpty()) {
                    if (carFrames.length() > 0) carFrames.append(",");
                    carFrames.append(Json.quote(String.valueOf(minute))).append(":{");
                    boolean firstCar = true;
                    for (Map.Entry<Elevator, ElevatorCarSnapshot> entry : snapshot.getElevatorStates().entrySet()) {
                        if (!firstCar) carFrames.append(",");
                        firstCar = false;
                        ElevatorCarSnapshot car = entry.getValue();
                        carFrames.append(Json.quote(entry.getKey().getId())).append(":{")
                                .append("\"level\":").append(car.getPositionLevel())
                                .append(",\"phase\":").append(Json.quote(car.getPhase().name()))
                                .append(",\"direction\":").append(Json.quote(car.getDirection().name()))
                                .append(",\"onboard\":").append(car.getOnboardCount())
                                .append(",\"queued\":").append(car.getQueuedCount())
                                .append(",\"ratedCapacity\":").append(car.getRatedCapacity())
                                .append(",\"boardingCapacity\":").append(car.getBoardingCapacity())
                                .append(",\"areaOccupancy\":").append(Double.isFinite(car.getAreaOccupancyRatio())
                                        ? String.valueOf(car.getAreaOccupancyRatio()) : "null").append("}");
                    }
                    carFrames.append("}");
                }
                StringBuilder elevatorFrame = new StringBuilder();
                for (Elevator elevator : campus.getElevators()) {
                    int demand = occupancy.getElevatorDemand(elevator);
                    int queued = occupancy.getElevatorQueued(elevator);
                    if (demand == 0 && queued == 0) continue;
                    if (elevatorFrame.length() > 0) elevatorFrame.append(",");
                    elevatorFrame.append(Json.quote(elevator.getId())).append(":[")
                            .append(demand).append(",").append(queued).append("]");
                }
                if (elevatorFrame.length() > 0) {
                    if (elevatorFrames.length() > 0) elevatorFrames.append(",");
                    elevatorFrames.append(Json.quote(String.valueOf(minute))).append(":{")
                            .append(elevatorFrame).append("}");
                }
                StringBuilder walkFrame = new StringBuilder();
                for (int i = 0; i < links.size(); i++) {
                    WalkMetrics metrics = snapshot.getWalkMetrics(links.get(i));
                    if (metrics == null || (metrics.queued == 0 && metrics.forwardDemand == 0
                            && metrics.reverseDemand == 0 && metrics.throughput == 0
                            && occupancy.getLinkCount(links.get(i)) == 0)) continue;
                    if (walkFrame.length() > 0) walkFrame.append(",");
                    walkFrame.append(Json.quote(String.valueOf(i))).append(":[");
                    double[] values = {metrics.density, metrics.forwardDemand, metrics.reverseDemand,
                            metrics.throughput, metrics.queuedFrom, metrics.queuedTo, metrics.longestWaitSeconds};
                    for (int j = 0; j < values.length; j++) {
                        if (j > 0) walkFrame.append(",");
                        walkFrame.append(Double.isFinite(values[j]) ? String.valueOf(Math.round(values[j]*10000)/10000.0) : "null");
                    }
                    walkFrame.append(",").append(Json.quote(metrics.getStatus())).append(",")
                            .append(Math.round(metrics.admittedDelaySeconds * 10000) / 10000.0).append("]");
                }
                if (walkFrame.length() > 0) {
                    if (walk.length() > 0) walk.append(",");
                    walk.append(Json.quote(String.valueOf(minute))).append(":{").append(walkFrame).append("}");
                }

                int[] counts = new int[floors.size()];
                for (int i = 0; i < floors.size(); i++) {
                    counts[i] = occupancy.getFloorCount(floors.get(i));
                }
                if (previousFloorCounts == null || !java.util.Arrays.equals(counts, previousFloorCounts)) {
                    if (occ.length() > 0) occ.append(",");
                    occ.append("\"").append(minute).append("\":[");
                    for (int i = 0; i < counts.length; i++) {
                        if (i > 0) occ.append(",");
                        occ.append(counts[i]);
                    }
                    occ.append("]");
                    previousFloorCounts = counts;
                }

                StringBuilder onLinks = new StringBuilder();
                for (int i = 0; i < links.size(); i++) {
                    int count = occupancy.getLinkCount(links.get(i));
                    if (count > 0) {
                        if (onLinks.length() > 0) onLinks.append(",");
                        onLinks.append("[").append(i).append(",").append(count).append("]");
                    }
                }
                if (onLinks.length() > 0) {
                    if (move.length() > 0) move.append(",");
                    move.append("\"").append(minute).append("\":[").append(onLinks).append("]");
                }

                StringBuilder pairs = new StringBuilder();
                for (Map.Entry<String, Integer> entry : snapshot.getBuildingFlows().entrySet()) {
                    String[] parts = entry.getKey().split("\\|");
                    Integer from = buildingIndex.get(parts[0]);
                    Integer to = buildingIndex.get(parts[1]);
                    if (from == null || to == null) continue;
                    if (pairs.length() > 0) pairs.append(",");
                    pairs.append("[").append(from).append(",").append(to)
                            .append(",").append(entry.getValue()).append("]");
                }
                if (pairs.length() > 0) {
                    if (flow.length() > 0) flow.append(",");
                    flow.append("\"").append(minute).append("\":[").append(pairs).append("]");
                }

                if (snapshot.getInClassCount() > 0 || snapshot.getMovingCount() > 0
                        || snapshot.getWaitingCount() > 0) {
                    if (stat.length() > 0) stat.append(",");
                    stat.append("\"").append(minute).append("\":[")
                            .append(snapshot.getInClassCount()).append(",")
                            .append(snapshot.getMovingCount()).append(",")
                            .append(snapshot.getWaitingCount()).append("]");
                }
            }

            json.append("\"occ\":{").append(occ).append("}");
            json.append(",\"move\":{").append(move).append("}");
            json.append(",\"flow\":{").append(flow).append("}");
            json.append(",\"stat\":{").append(stat).append("}");
            json.append(",\"walk\":{").append(walk).append("}");
            json.append(",\"elevator\":{").append(elevatorFrames).append("}");
            if (carFrames.length() > 0) json.append(",\"cars\":{").append(carFrames).append("}");
            json.append("}");
        }
        json.append("}");
    }
}
