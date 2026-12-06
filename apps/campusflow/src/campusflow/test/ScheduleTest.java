package campusflow.test;

import campusflow.model.Schedule;

/** 시각 변환. 자정 기준 분 단위 int 와 "HH:mm" 사이를 오간다. */
public class ScheduleTest implements TestSuite {
    public String getName() {
        return "시각 변환 (Schedule)";
    }

    public void run(Assertions check) {
        check.same("자정", 0, Schedule.parseTime("00:00"));
        check.same("1교시 시작", 9 * 60 + 30, Schedule.parseTime("09:30"));
        check.same("0교시 시작", 9 * 60, Schedule.parseTime("09:00"));
        check.same("야간 수업 종료", 22 * 60 + 20, Schedule.parseTime("22:20"));
        check.same("앞자리 0 없는 시각", 9 * 60 + 5, Schedule.parseTime("9:05"));

        check.same("포맷 자정", "00:00", Schedule.formatTime(0));
        check.same("포맷 1교시", "09:30", Schedule.formatTime(9 * 60 + 30));
        check.same("포맷 정오", "12:00", Schedule.formatTime(12 * 60));
        check.same("포맷 야간", "22:20", Schedule.formatTime(22 * 60 + 20));

        // 왕복 — 하루 전 구간에서 값이 보존되어야 한다.
        for (int minutes = 0; minutes < 24 * 60; minutes++) {
            int roundTrip = Schedule.parseTime(Schedule.formatTime(minutes));
            if (roundTrip != minutes) {
                check.fail("왕복 변환 어긋남 — " + minutes + "분 → "
                        + Schedule.formatTime(minutes) + " → " + roundTrip);
                break;
            }
            check.counted();
        }
    }
}
