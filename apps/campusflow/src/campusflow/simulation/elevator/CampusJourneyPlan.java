package campusflow.simulation.elevator;

import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.Schedule;
import campusflow.model.Student;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 한 학생의 하루 계획. 경로·계획 출발은 호출자가 명시하며 선택 확률이나 시간 기본값은 없다. */
public final class CampusJourneyPlan {
    public static final class Visit {
        private final Schedule schedule;
        private final double plannedDepartureSeconds;
        private final List<Link> route;

        public Visit(Schedule schedule, double plannedDepartureSeconds, List<Link> route) {
            if (schedule == null || route == null
                    || !Double.isFinite(plannedDepartureSeconds) || plannedDepartureSeconds < 0
                    || schedule.getStartMinutes() < 0 || schedule.getEndMinutes() <= schedule.getStartMinutes()) {
                throw new IllegalArgumentException("수업·계획 출발 시각·경로를 확인하세요.");
            }
            for (Link link : route) {
                if (link == null) throw new IllegalArgumentException("경로에 빈 간선을 넣을 수 없습니다.");
            }
            this.schedule = schedule;
            this.plannedDepartureSeconds = plannedDepartureSeconds;
            this.route = Collections.unmodifiableList(new ArrayList<Link>(route));
        }
        public Schedule getSchedule() { return schedule; }
        public double getPlannedDepartureSeconds() { return plannedDepartureSeconds; }
        public List<Link> getRoute() { return route; }
    }

    private final String studentId, day;
    private final Floor origin;
    private final double walkingSpeed;
    private final List<Visit> visits;

    public CampusJourneyPlan(Student student, String day, List<Visit> visits) {
        if (student == null || student.getStudentId() == null || student.getStudentId().trim().isEmpty()
                || student.getStartFloor() == null || !Double.isFinite(student.getWalkingSpeed())
                || student.getWalkingSpeed() <= 0 || day == null || day.trim().isEmpty()
                || visits == null) {
            throw new IllegalArgumentException("학생·요일·하루 이동 계획을 확인하세요.");
        }
        for (Visit visit : visits) {
            if (visit == null) throw new IllegalArgumentException("빈 수업 방문 계획을 넣을 수 없습니다.");
        }
        List<Schedule> schedules = new ArrayList<Schedule>();
        for (Schedule schedule : student.getTimeTable().getSchedules()) {
            if (day.equals(schedule.getDay())) schedules.add(schedule);
        }
        if (schedules.size() != visits.size()) {
            throw new IllegalArgumentException("선택한 요일의 모든 수업을 시간표 순서로 입력하세요.");
        }
        int end = 0;
        for (int i = 0; i < visits.size(); i++) {
            Schedule schedule = visits.get(i).getSchedule();
            if (schedule != schedules.get(i) || schedule.getStartMinutes() < end) {
                throw new IllegalArgumentException("수업은 학생의 등록 시간표 객체이며 겹치지 않는 시간순이어야 합니다.");
            }
            end = schedule.getEndMinutes();
        }
        studentId = student.getStudentId().trim();
        this.day = day;
        origin = student.getStartFloor();
        walkingSpeed = student.getWalkingSpeed();
        this.visits = Collections.unmodifiableList(new ArrayList<Visit>(visits));
    }
    public String getStudentId() { return studentId; }
    public String getDay() { return day; }
    public Floor getOrigin() { return origin; }
    public double getWalkingSpeed() { return walkingSpeed; }
    public List<Visit> getVisits() { return visits; }
}
