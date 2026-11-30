package campusflow.simulation.elevator;

import campusflow.model.Floor;
import campusflow.model.Schedule;
import campusflow.model.Student;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 시간표 순서의 선택 기록과 기존 실행 API에 전달할 고정 경로 계획을 함께 보관한다. */
public final class ModeChoiceJourneyPlan {
    private final CampusJourneyPlan plan;
    private final List<ModeChoicePlanner.Decision> decisions;

    public ModeChoiceJourneyPlan(ModeChoicePlanner planner, Student student, String day,
            List<Double> plannedDepartureSeconds) {
        if (planner == null || student == null || day == null || day.trim().isEmpty()
                || plannedDepartureSeconds == null) {
            throw new IllegalArgumentException("선택기·학생·요일·계획 출발 시각 목록이 필요합니다.");
        }
        List<Schedule> schedules = new ArrayList<Schedule>();
        for (Schedule schedule : student.getTimeTable().getSchedules()) {
            if (day.equals(schedule.getDay())) schedules.add(schedule);
        }
        if (schedules.size() != plannedDepartureSeconds.size()) {
            throw new IllegalArgumentException("선택한 요일의 모든 수업에 계획 출발 시각을 명시하세요.");
        }
        List<CampusJourneyPlan.Visit> visits = new ArrayList<CampusJourneyPlan.Visit>();
        List<ModeChoicePlanner.Decision> records = new ArrayList<ModeChoicePlanner.Decision>();
        Floor from = student.getStartFloor();
        for (int i = 0; i < schedules.size(); i++) {
            Schedule schedule = schedules.get(i);
            Double departure = plannedDepartureSeconds.get(i);
            if (departure == null) throw new IllegalArgumentException("계획 출발 시각을 생략할 수 없습니다.");
            ModeChoicePlanner.Decision decision = planner.choose(from, schedule.getFloor(), student.getWalkingSpeed());
            if (!decision.isReachable()) {
                throw new IllegalArgumentException("학생 " + student.getStudentId() + "의 " + (i + 1)
                        + "번째 수업으로 이용 가능한 경로가 없습니다.");
            }
            records.add(decision);
            visits.add(new CampusJourneyPlan.Visit(schedule, departure, decision.getSelected().getRoute()));
            from = schedule.getFloor();
        }
        plan = new CampusJourneyPlan(student, day, visits);
        decisions = Collections.unmodifiableList(records);
    }
    public CampusJourneyPlan getPlan() { return plan; }
    /** 계획의 수업 방문과 같은 순서. 계획의 학생 ID·수업과 함께 해석한다. */
    public List<ModeChoicePlanner.Decision> getDecisions() { return decisions; }
}
