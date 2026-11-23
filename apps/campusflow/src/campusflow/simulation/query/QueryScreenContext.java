package campusflow.simulation.query;

import campusflow.model.Floor;
import campusflow.model.Link;

/** 현재 GUI가 선택해 표시 중인 시뮬레이션 시점. */
public final class QueryScreenContext {
    private final String day;
    private final int timeMinutes;
    private final Floor selectedFloor;
    private final Link selectedLink;

    public QueryScreenContext(String day, int timeMinutes) {
        this(day, timeMinutes, null, null);
    }

    /** 현재 화면이 실제로 선택한 층 또는 간선 객체를 함께 전달한다. */
    public QueryScreenContext(String day, int timeMinutes, Floor selectedFloor, Link selectedLink) {
        this.day = day;
        this.timeMinutes = timeMinutes;
        this.selectedFloor = selectedFloor;
        this.selectedLink = selectedLink;
    }

    public String getDay() { return day; }
    public int getTimeMinutes() { return timeMinutes; }
    public Floor getSelectedFloor() { return selectedFloor; }
    public Link getSelectedLink() { return selectedLink; }
}
