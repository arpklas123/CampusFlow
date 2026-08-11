package campusflow.simulation;

import campusflow.model.Link;
import campusflow.model.Schedule;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 한 시점의 계산 결과. 만들어진 뒤에는 바뀌지 않는다.
 *
 * 같은 (요일, 시각)으로 계산하면 언제나 같은 스냅샷이 나온다.
 * 두 시점을 나란히 놓고 비교하거나 시간을 되감을 수 있다.
 */
public class SimulationSnapshot {
    private final String day;
    private final int timeMinutes;
    private final Occupancy occupancy;
    private final List<Link> bottlenecks;
    private final List<String> movementLogs;
    private final int inClassCount;
    private final int movingCount;

    public SimulationSnapshot(String day, int timeMinutes, Occupancy occupancy,
                              List<Link> bottlenecks, List<String> movementLogs,
                              int inClassCount, int movingCount) {
        this.day = day;
        this.timeMinutes = timeMinutes;
        this.occupancy = occupancy;
        this.bottlenecks = Collections.unmodifiableList(new ArrayList<Link>(bottlenecks));
        this.movementLogs = Collections.unmodifiableList(new ArrayList<String>(movementLogs));
        this.inClassCount = inClassCount;
        this.movingCount = movingCount;
    }

    public String getDay() {
        return day;
    }

    public int getTimeMinutes() {
        return timeMinutes;
    }

    public Occupancy getOccupancy() {
        return occupancy;
    }

    public List<Link> getBottlenecks() {
        return bottlenecks;
    }

    public List<String> getMovementLogs() {
        return movementLogs;
    }

    /** 수업 중인 인원. */
    public int getInClassCount() {
        return inClassCount;
    }

    /** 이동 중인 인원. */
    public int getMovingCount() {
        return movingCount;
    }

    public String getTimeText() {
        return day + " " + Schedule.formatTime(timeMinutes);
    }
}
