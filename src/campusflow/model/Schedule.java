package campusflow.model;

public class Schedule {
    private final String day;
    private final int timeMinutes;
    private final int endTimeMinutes;
    private final String destinationBuildingName;
    private final String room;
    private final String subject;

    public Schedule(String day, int timeMinutes, int endTimeMinutes, String destinationBuildingName, String room, String subject) {
        this.day = day;
        this.timeMinutes = timeMinutes;
        this.endTimeMinutes = endTimeMinutes;
        this.destinationBuildingName = destinationBuildingName;
        this.room = room;
        this.subject = subject;
    }

    public Schedule(int timeMinutes, String destinationBuildingName) {
        this("월", timeMinutes, timeMinutes, destinationBuildingName, "", "");
    }

    public String getDay() {
        return day;
    }

    public int getTimeMinutes() {
        return timeMinutes;
    }

    public int getEndTimeMinutes() {
        return endTimeMinutes;
    }

    public String getDestinationBuildingName() {
        return destinationBuildingName;
    }

    public String getRoom() {
        return room;
    }

    public String getSubject() {
        return subject;
    }

    public boolean isActiveAt(String currentDay, int currentTimeMinutes) {
        return day.equals(currentDay) && timeMinutes <= currentTimeMinutes && currentTimeMinutes < endTimeMinutes;
    }

    public boolean isMoveTimeAt(String currentDay, int currentTimeMinutes, int prepareMinutes) {
        return day.equals(currentDay)
                && timeMinutes - prepareMinutes <= currentTimeMinutes
                && currentTimeMinutes < timeMinutes;
    }

    public String getClassText() {
        StringBuilder builder = new StringBuilder();
        if (subject != null && !subject.isEmpty()) {
            builder.append(subject).append(" ");
        }
        builder.append(destinationBuildingName);
        return builder.toString();
    }

    public static int parseTime(String text) {
        String[] parts = text.trim().split(":");
        if (parts.length != 2) {
            throw new IllegalArgumentException("시간 형식은 HH:mm 이어야 합니다: " + text);
        }
        int hour = Integer.parseInt(parts[0]);
        int minute = Integer.parseInt(parts[1]);
        return hour * 60 + minute;
    }

    public static String formatTime(int minutes) {
        int hour = minutes / 60;
        int minute = minutes % 60;
        return String.format("%02d:%02d", hour, minute);
    }
}
