package campusflow.model;

public enum CongestionLevel {
    LOW("LOW", "여유"),
    MEDIUM("MEDIUM", "보통"),
    HIGH("HIGH", "혼잡");

    private final String code;
    private final String description;

    CongestionLevel(String code, String description) {
        this.code = code;
        this.description = description;
    }

    public String getCode() {
        return code;
    }

    public String getDescription() {
        return description;
    }
}
