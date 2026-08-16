package campusflow.model;

/**
 * 캠퍼스 지도에 놓이는 지점의 종류.
 *
 * {@link #LECTURE}만 시뮬레이션 노드({@link Building})와 연결된다.
 * 나머지는 좌표만 확보해 둔 상태이며, 생활관과 정류장을 출발 노드로 도입하면
 * 그때 그래프에 들어온다.
 */
public enum PlaceKind {
    LECTURE("강의동"),
    FACILITY("편의시설"),
    DORM("생활관"),
    FIELD("운동장"),
    STOP("정류장"),
    GATE("교문");

    private final String description;

    PlaceKind(String description) {
        this.description = description;
    }

    public String getDescription() {
        return description;
    }
}
