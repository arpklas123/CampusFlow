package campusflow.model;

/**
 * 수업 한 칸. 요일 + 시작·종료 시각 + 강의가 열리는 층.
 *
 * 연강은 하나로 합쳐져 들어온다. "화1,2,3"은 09:30~12:20 한 칸이다.
 * 시각은 자정 기준 분 단위 정수로 다룬다.
 */
public class Schedule {
    private final String day;
    private final int startMinutes;
    private final int endMinutes;
    private final Floor floor;
    private final String room;
    private final String subject;

    public Schedule(String day, int startMinutes, int endMinutes,
                    Floor floor, String room, String subject) {
        this.day = day;
        this.startMinutes = startMinutes;
        this.endMinutes = endMinutes;
        this.floor = floor;
        this.room = room;
        this.subject = subject;
    }

    public String getDay() {
        return day;
    }

    public int getStartMinutes() {
        return startMinutes;
    }

    public int getEndMinutes() {
        return endMinutes;
    }

    public Floor getFloor() {
        return floor;
    }

    public String getRoom() {
        return room;
    }

    public String getSubject() {
        return subject;
    }

    /** 해당 시각에 수업 중인가. */
    public boolean isActiveAt(String currentDay, int currentMinutes) {
        return day.equals(currentDay)
                && startMinutes <= currentMinutes
                && currentMinutes < endMinutes;
    }

    /** "자료구조 공학-4F 401" 형태의 표시 문자열. */
    public String getDisplayText() {
        StringBuilder builder = new StringBuilder();
        if (subject != null && !subject.isEmpty()) {
            builder.append(subject).append(" ");
        }
        builder.append(floor.getId());
        if (room != null && !room.isEmpty()) {
            builder.append(" ").append(room);
        }
        return builder.toString();
    }

    public static int parseTime(String text) {
        String[] parts = text.trim().split(":");
        if (parts.length != 2) {
            throw new IllegalArgumentException("시간 형식은 HH:mm 이어야 합니다: " + text);
        }
        return Integer.parseInt(parts[0]) * 60 + Integer.parseInt(parts[1]);
    }

    public static String formatTime(int minutes) {
        return String.format("%02d:%02d", minutes / 60, minutes % 60);
    }

    @Override
    public String toString() {
        return day + " " + formatTime(startMinutes) + "-" + formatTime(endMinutes)
                + " " + getDisplayText();
    }
}
