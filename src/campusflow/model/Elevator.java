package campusflow.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 호기별 등록 사양과 명시적인 평균 대기 시나리오. 생성 후 불변이다. */
public final class Elevator {
    private final String id;
    private final List<Floor> stops;
    private final int capacity;
    private final double speed, floorHeight, waitSeconds, doorSeconds;
    private final String source;

    public Elevator(String id, List<Floor> stops, int capacity, double speed,
                    double floorHeight, double waitSeconds, double doorSeconds, String source) {
        if (id == null || id.trim().isEmpty() || stops == null || stops.size() < 2
                || capacity <= 0 || !positive(speed) || !positive(floorHeight)
                || !nonnegative(waitSeconds) || !nonnegative(doorSeconds)
                || source == null || source.trim().isEmpty()) {
            throw new IllegalArgumentException("엘리베이터 식별자·정차 층·정원·시간·근거를 확인하세요.");
        }
        Set<Floor> unique = new HashSet<Floor>();
        Building building = stops.get(0) == null ? null : stops.get(0).getBuilding();
        for (Floor floor : stops) {
            if (floor == null || floor.getBuilding() != building || !unique.add(floor)) {
                throw new IllegalArgumentException("엘리베이터 정차 층은 같은 건물의 서로 다른 층이어야 합니다.");
            }
            level(floor);
        }
        this.id = id;
        this.stops = Collections.unmodifiableList(new ArrayList<Floor>(stops));
        this.capacity = capacity;
        this.speed = speed;
        this.floorHeight = floorHeight;
        this.waitSeconds = waitSeconds;
        this.doorSeconds = doorSeconds;
        this.source = source;
    }

    private static boolean positive(double value) { return Double.isFinite(value) && value > 0; }
    private static boolean nonnegative(double value) { return Double.isFinite(value) && value >= 0; }

    /** B1과 1층 사이를 한 층 높이로 센다. */
    public static int level(Floor floor) {
        String label = floor.getLabel();
        try {
            boolean basement = label.startsWith("B");
            int number = Integer.parseInt(basement ? label.substring(1) : label);
            if (number <= 0) throw new NumberFormatException();
            return basement ? 1 - number : number;
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("엘리베이터 층 표기는 B1 또는 양의 정수여야 합니다: " + label);
        }
    }

    public String getId() { return id; }
    public List<Floor> getStops() { return stops; }
    public Building getBuilding() { return stops.get(0).getBuilding(); }
    public int getCapacity() { return capacity; }
    public double getSpeed() { return speed; }
    public double getFloorHeight() { return floorHeight; }
    public double getWaitSeconds() { return waitSeconds; }
    public double getDoorSeconds() { return doorSeconds; }
    public String getSource() { return source; }

    public double distance(Floor from, Floor to) {
        return Math.abs((double) level(to) - level(from)) * floorHeight;
    }
}
