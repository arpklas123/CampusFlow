package campusflow.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class TimeTable {
    private final List<Schedule> schedules = new ArrayList<Schedule>();

    public void addSchedule(Schedule schedule) {
        schedules.add(schedule);
        Collections.sort(schedules, new Comparator<Schedule>() {
            @Override
            public int compare(Schedule a, Schedule b) {
                int dayCompare = dayOrder(a.getDay()) - dayOrder(b.getDay());
                if (dayCompare != 0) return dayCompare;
                return Integer.compare(a.getTimeMinutes(), b.getTimeMinutes());
            }
        });
    }

    public Schedule findScheduleAt(int timeMinutes) {
        for (Schedule schedule : schedules) {
            if (schedule.getTimeMinutes() == timeMinutes) {
                return schedule;
            }
        }
        return null;
    }

    public Schedule findActiveSchedule(String day, int timeMinutes) {
        for (Schedule schedule : schedules) {
            if (schedule.isActiveAt(day, timeMinutes)) {
                return schedule;
            }
        }
        return null;
    }

    public Schedule findMoveSchedule(String day, int timeMinutes, int prepareMinutes) {
        for (Schedule schedule : schedules) {
            if (schedule.isMoveTimeAt(day, timeMinutes, prepareMinutes)) {
                return schedule;
            }
        }
        return null;
    }

    public List<Schedule> getSchedules() {
        return Collections.unmodifiableList(schedules);
    }

    private int dayOrder(String day) {
        if ("월".equals(day)) return 1;
        if ("화".equals(day)) return 2;
        if ("수".equals(day)) return 3;
        if ("목".equals(day)) return 4;
        if ("금".equals(day)) return 5;
        return 9;
    }
}
