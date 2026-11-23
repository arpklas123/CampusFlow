package campusflow.model;

/**
 * 간선 종류.
 *
 * {@code STAIR}는 한 건물 안에서 인접한 두 층을 잇고,
 * {@code WALK}는 건물과 건물의 1층을 잇는다.
 */
public enum LinkType {
    STAIR("계단"),
    WALK("도보"),
    ELEVATOR("엘리베이터");

    private final String description;

    LinkType(String description) {
        this.description = description;
    }

    public String getDescription() {
        return description;
    }
}
