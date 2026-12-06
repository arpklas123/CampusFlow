package campusflow.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 한 학생의 시간표.
 *
 * 정렬은 {@link #sort()}로 한 번만 한다. 삽입할 때마다 정렬하면
 * 5만 행 규모 로딩에서 비용이 감당되지 않는다.
 */
public class TimeTable {
    private static final Comparator<Schedule> BY_DAY_AND_TIME = new Comparator<Schedule>() {
        @Override
        public int compare(Schedule a, Schedule b) {
            int byDay = Days.order(a.getDay()) - Days.order(b.getDay());
            if (byDay != 0) return byDay;
            return Integer.compare(a.getStartMinutes(), b.getStartMinutes());
        }
    };

    private final List<Schedule> schedules = new ArrayList<Schedule>();

    /** 추가만 한다. 다 넣은 뒤 {@link #sort()}를 부를 것. */
    public void add(Schedule schedule) {
        schedules.add(schedule);
    }

    public void sort() {
        Collections.sort(schedules, BY_DAY_AND_TIME);
    }

    public List<Schedule> getSchedules() {
        return Collections.unmodifiableList(schedules);
    }

    public boolean isEmpty() {
        return schedules.isEmpty();
    }

    /** 그 시각에 진행 중인 수업. 없으면 null. */
    public Schedule findActiveAt(String day, int minutes) {
        for (Schedule schedule : schedules) {
            if (schedule.isActiveAt(day, minutes)) {
                return schedule;
            }
        }
        return null;
    }

    /** 그 시각 이후 같은 요일에 처음 시작하는 수업. 없으면 null. */
    public Schedule findNextAfter(String day, int minutes) {
        Schedule best = null;
        for (Schedule schedule : schedules) {
            if (!schedule.getDay().equals(day)) continue;
            if (schedule.getStartMinutes() <= minutes) continue;
            if (best == null || schedule.getStartMinutes() < best.getStartMinutes()) {
                best = schedule;
            }
        }
        return best;
    }

    /** 그 시각까지 같은 요일에 이미 끝난 수업 중 마지막 것. 없으면 null. */
    public Schedule findLastEndedBy(String day, int minutes) {
        Schedule best = null;
        for (Schedule schedule : schedules) {
            if (!schedule.getDay().equals(day)) continue;
            if (schedule.getEndMinutes() > minutes) continue;
            if (best == null || schedule.getEndMinutes() > best.getEndMinutes()) {
                best = schedule;
            }
        }
        return best;
    }
}
