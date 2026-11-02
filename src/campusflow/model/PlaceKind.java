package campusflow.model;

/**
 * 캠퍼스 지도에 놓이는 지점의 종류.
 *
 * 실외 합류점과 진입점도 정원 0의 Floor로 경로 그래프에 참여한다.
 * JUNCTION / ENTRANCE는 실제 건물이나 수업 장소가 아니다.
 */
public enum PlaceKind {
    LECTURE("강의동"),
    FACILITY("편의시설"),
    DORM("생활관"),
    FIELD("운동장"),
    STOP("정류장"),
    GATE("교문"),
    JUNCTION("보행로 합류점"),
    ENTRANCE("건물 진입점");

    public boolean isWalkNode() {
        return this == JUNCTION || this == ENTRANCE;
    }

    private final String description;

    PlaceKind(String description) {
        this.description = description;
    }

    public String getDescription() {
        return description;
    }
}
