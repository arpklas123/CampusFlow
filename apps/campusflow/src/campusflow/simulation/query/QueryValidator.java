package campusflow.simulation.query;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.CampusLayout;
import campusflow.model.Days;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;

/** 허용된 자연어 조회 조건만 기존 엔진에 전달한다. */
public final class QueryValidator {
    private static final String WEST_FIELD_MAP_NAME = "운동장(서)";
    private static final String WEST_FIELD_QUERY_NAME = "서쪽 운동장";
    private final Campus campus;
    private final CampusLayout layout;

    public QueryValidator(Campus campus, CampusLayout layout) {
        this.campus = campus;
        this.layout = layout;
    }

    /** 화면 시점 참조를 확정하고 실제 캠퍼스에 존재하는 조건만 통과시킨다. */
    public ValidatedQuery validate(QueryCondition condition, QueryScreenContext screen) {
        if (condition == null || condition.getType() == null) {
            throw new IllegalArgumentException("조회 종류가 필요합니다.");
        }
        if (condition.getType() == QueryCondition.Type.CURRENT_SUMMARY && !condition.usesScreenTime()) {
            throw new IllegalArgumentException("현재 선택 결과는 화면 시점으로만 조회할 수 있습니다.");
        }
        String day = condition.usesScreenTime() ? screenDay(screen) : condition.getDay();
        int minutes = condition.usesScreenTime() ? screenMinutes(screen) : condition.getTimeMinutes();
        validateDay(day);
        validateTime(minutes);
        if (condition.getTargets().isEmpty()) {
            throw new IllegalArgumentException("조회 대상이 필요합니다.");
        }
        if (condition.getMetric() == null) {
            throw new IllegalArgumentException("조회 지표가 필요합니다.");
        }
        Building building;
        if (condition.getType() == QueryCondition.Type.CURRENT_SUMMARY
                && (condition.getPlaceText() == null || condition.getPlaceText().trim().isEmpty())) {
            if (screen == null || (screen.getSelectedBuilding() == null
                    && screen.getSelectedFloor() == null && screen.getSelectedLink() == null)) {
                throw new IllegalArgumentException("현재 선택 대상이 필요합니다.");
            }
            if (screen.getSelectedBuilding() != null) {
                building = screen.getSelectedBuilding();
                if (!campus.getBuildings().contains(building)) {
                    throw new IllegalArgumentException("현재 선택된 건물을 확인할 수 없습니다.");
                }
            } else {
                building = screen.getSelectedFloor() != null ? screen.getSelectedFloor().getBuilding()
                        : screen.getSelectedLink().getFrom().getBuilding();
            }
        } else building = resolveBuilding(condition.getPlaceText());
        Floor selectedFloor = null;
        Link selectedLink = null;
        boolean specificFloor = condition.getType() == QueryCondition.Type.FLOOR_SNAPSHOT
                || (condition.getType() == QueryCondition.Type.COMPARE && condition.getFloorText() != null);
        if (condition.getType() == QueryCondition.Type.BUILDING_COUNT || specificFloor) {
            if (!condition.getTargets().equals(java.util.Collections.singletonList(QueryCondition.Target.FLOOR))) {
                throw new IllegalArgumentException("건물 전체와 단일 층 조회는 층 재실 결과만 지원합니다.");
            }
            if (condition.getType() == QueryCondition.Type.BUILDING_COUNT
                    && condition.getMetric() != QueryCondition.Metric.COUNT) {
                throw new IllegalArgumentException("건물 전체 인원은 인원 기준으로 조회합니다.");
            }
            if (specificFloor) {
                selectedFloor = resolveFloor(building, condition.getFloorText());
            }
        }
        if (condition.getType() == QueryCondition.Type.CURRENT_SUMMARY) {
            if (screen == null || condition.getTargets().size() != 1) {
                throw new IllegalArgumentException("현재 선택 대상 하나가 필요합니다.");
            }
            QueryCondition.Target target = condition.getTargets().get(0);
            if (target == QueryCondition.Target.FLOOR) {
                selectedFloor = screen.getSelectedFloor();
                boolean selectedFloorMatches = selectedFloor != null
                        && campus.getFloor(selectedFloor.getId()) == selectedFloor
                        && selectedFloor.getBuilding() == building;
                boolean selectedBuildingMatches = selectedFloor == null
                        && screen.getSelectedBuilding() == building;
                if ((!selectedFloorMatches && !selectedBuildingMatches) || screen.getSelectedLink() != null) {
                    throw new IllegalArgumentException("현재 선택된 층이 조회 장소와 일치하지 않습니다.");
                }
            } else {
                selectedLink = screen.getSelectedLink();
                LinkType expected = target == QueryCondition.Target.STAIR ? LinkType.STAIR : LinkType.WALK;
                if (selectedLink == null || !campus.getLinks().contains(selectedLink)
                        || selectedLink.getType() != expected || screen.getSelectedFloor() != null
                        || screen.getSelectedBuilding() != null
                        || (expected == LinkType.STAIR && selectedLink.getTo().getBuilding() != building)
                        || (selectedLink.getFrom().getBuilding() != building
                        && selectedLink.getTo().getBuilding() != building)) {
                    throw new IllegalArgumentException("현재 선택된 간선이 조회 장소·대상과 일치하지 않습니다.");
                }
            }
        }
        String comparisonDay = null;
        int comparisonMinutes = -1;
        if (condition.getType() == QueryCondition.Type.COMPARE) {
            comparisonDay = condition.usesComparisonScreenTime() ? screenDay(screen) : condition.getComparisonDay();
            comparisonMinutes = condition.usesComparisonScreenTime()
                    ? screenMinutes(screen) : condition.getComparisonTimeMinutes();
            validateDay(comparisonDay);
            validateTime(comparisonMinutes);
        }
        CampusLayout.Place place = layout.findByBuilding(building.getName());
        // 본관은 사용자 결정에 따른 이름을, 다른 강의동은 지도 표시명을 사용한다.
        // 생활관 번호 표시명은 기존 배치 규칙을 유지한다.
        String placeDisplayName = "본관".equals(building.getName()) ? building.getName()
                : place != null && place.isLecture()
                ? place.getDisplayName() : layout.displayName(building.getName());
        return new ValidatedQuery(condition.getType(), day, minutes, comparisonDay, comparisonMinutes, building,
                condition.getTargets(), condition.getMetric(), selectedFloor, selectedLink, placeDisplayName);
    }

    java.util.List<String> semanticBuildings() {
        java.util.List<String> names = new java.util.ArrayList<String>();
        for (Building building : campus.getBuildings()) if (building.isLecture()) names.add(building.getName());
        return java.util.List.copyOf(names);
    }

    private String screenDay(QueryScreenContext screen) {
        if (screen == null) throw new IllegalArgumentException("현재 화면 시점이 필요합니다.");
        return screen.getDay();
    }

    private int screenMinutes(QueryScreenContext screen) {
        if (screen == null) throw new IllegalArgumentException("현재 화면 시점이 필요합니다.");
        return screen.getTimeMinutes();
    }

    private void validateDay(String day) {
        if (!Days.all().contains(day)) {
            throw new IllegalArgumentException("조회할 요일이 올바르지 않습니다: " + day);
        }
    }

    private void validateTime(int minutes) {
        if (minutes < 0 || minutes >= 24 * 60) {
            throw new IllegalArgumentException("조회 시각은 00:00부터 23:59 사이여야 합니다.");
        }
    }

    /** 내부 건물명·ID를 우선 찾고 지도 표시명은 기존 건물 객체로만 연결한다. */
    Building resolveBuilding(String placeText) {
        if (placeText == null || placeText.trim().isEmpty()) {
            throw new IllegalArgumentException("조회할 장소가 필요합니다.");
        }
        Building building = campus.getBuilding(placeText);
        if (building != null) return building;
        for (CampusLayout.Place place : layout.getPlaces()) {
            boolean westFieldAlias = WEST_FIELD_QUERY_NAME.equals(placeText)
                    && WEST_FIELD_MAP_NAME.equals(place.getName());
            if (!placeText.equals(place.getDisplayName()) && !placeText.equals(place.getName())
                    && !westFieldAlias) continue;
            building = campus.getBuilding(place.getBuildingName());
            if (building == null) building = campus.getBuilding(place.getName());
            if (building != null) return building;
        }
        throw new IllegalArgumentException("등록된 장소를 찾을 수 없습니다: " + placeText);
    }

    Floor resolveFloor(Building building, String text) {
        if (text != null) {
            String normalized = text.replaceAll("\\s+", "");
            for (Floor floor : building.getFloors()) {
                if (normalized.equalsIgnoreCase(floor.getId()) || normalized.equalsIgnoreCase(floor.getLabel())
                        || normalized.equals(floor.getDisplayLabel())) return floor;
            }
        }
        throw new IllegalArgumentException("해당 건물에서 조회할 층을 확인해 주세요.");
    }
}
