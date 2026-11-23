package campusflow.model;

/**
 * 건물의 한 층. 시뮬레이션 그래프의 노드다.
 *
 * 불변이다. 현재 인원 같은 가변 상태는 {@code simulation.Occupancy}가 따로 들고 있다.
 * 덕분에 같은 시각을 몇 번 계산해도 결과가 같다.
 *
 * 식별자는 {@code "본관-3F"} 형식이며 지하는 {@code "인문-B1F"}, {@code "자연-B2F"} 처럼 쓴다.
 * 층 표기 {@code label}은 지상이면 {@code "3"}, 지하면 {@code "B1"} 이다.
 * Campus에 등록된 인스턴스 자체를 맵 키로 사용한다. ID가 같아도 별개 객체는 대체할 수 없다.
 */
public class Floor {
    private final String id;
    private final Building building;
    private final String label;
    private final int capacity;
    private final int roomCount;
    private final int level;

    public Floor(String id, Building building, String label, int capacity, int roomCount) {
        try {
            if (label == null || !label.matches("B?[1-9][0-9]*")) {
                throw new NumberFormatException();
            }
            this.level = label.startsWith("B")
                    ? -Integer.parseInt(label.substring(1)) : Integer.parseInt(label);
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("층 표기가 올바르지 않습니다: " + label, invalid);
        }
        this.id = id;
        this.building = building;
        this.label = label;
        this.capacity = capacity;
        this.roomCount = roomCount;
    }

    public String getId() {
        return id;
    }

    public Building getBuilding() {
        return building;
    }

    /** 층 표기. 지상은 "1", "3", 지하는 "B1", "B2". */
    public String getLabel() {
        return label;
    }

    /** 그 층 강의실 정원의 합. 강의가 없는 층은 0이다. */
    public int getCapacity() {
        return capacity;
    }

    public int getRoomCount() {
        return roomCount;
    }

    public boolean isUnderground() {
        return label.startsWith("B");
    }

    public boolean isGround() {
        return "1".equals(label);
    }

    /** 지하는 음수, 지상은 양수. 정렬과 층수 차이 계산에 쓴다. */
    public int getLevel() {
        return level;
    }

    /** 화면 표기용. "3층", "지하1층". */
    public String getDisplayLabel() {
        return isUnderground() ? "지하" + label.substring(1) + "층" : label + "층";
    }

    @Override
    public String toString() {
        return id;
    }
}
