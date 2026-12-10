package campusflow.notification;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.Floor;

/** 설정에는 등록 객체 대신 안정적인 ID만 저장한다. */
public final class NotificationRule {
    private final String buildingId;
    private final String floorId;
    private final boolean enabled;
    private final boolean completed;

    public NotificationRule(String buildingId, String floorId, boolean enabled, boolean completed) {
        if (buildingId == null || buildingId.isBlank() || floorId == null) {
            throw new IllegalArgumentException("알림 대상 ID가 필요합니다.");
        }
        this.buildingId = buildingId;
        this.floorId = floorId;
        this.enabled = enabled;
        this.completed = completed;
    }
    public String getBuildingId() { return buildingId; }
    public String getFloorId() { return floorId; }
    public boolean isEnabled() { return enabled; }
    public boolean isCompleted() { return completed; }
    public String key() { return buildingId.length() + ":" + buildingId + floorId; }
    public NotificationRule withState(boolean on, boolean done) {
        return new NotificationRule(buildingId, floorId, on, done);
    }
    public Building building(Campus campus) {
        // Campus.getBuilding은 이름도 받으므로 ID 일치까지 확인한다.
        Building building = campus.getBuilding(buildingId);
        return building != null && buildingId.equals(building.getId()) ? building : null;
    }
    public Floor floor(Campus campus) { return floorId.isEmpty() ? null : campus.getFloor(floorId); }
    public boolean isAvailable(Campus campus) {
        Building building = building(campus);
        if (building == null || !building.isLecture()) return false;
        if (floorId.isEmpty()) return building.getCapacity() > 0;
        Floor floor = floor(campus);
        return floor != null && floor.getBuilding() == building && floor.getCapacity() > 0;
    }
    public String label(Campus campus) {
        Building building = building(campus);
        if (building == null) return buildingId + " (등록되지 않은 건물)";
        Floor floor = floor(campus);
        return building.getName() + (floorId.isEmpty() ? " 전체" : floor == null
                ? " / " + floorId + " (등록되지 않은 층)" : " " + floor.getDisplayLabel());
    }
}
