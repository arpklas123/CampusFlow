package campusflow.simulation.elevator;

import campusflow.model.Student;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 구간 경계를 보존해 실제 도착 때 선택한다. 기준 고정 계획은 검증/기존 출발 계약에만 사용한다. */
public final class LiveJourneyPlan {
    private final ElevatorNetwork network;
    private final CampusJourneyPlan baseline;
    private final List<SegmentedJourneyPlan.Visit> visits;

    public LiveJourneyPlan(ElevatorNetwork network, Student student, String day,
            List<SegmentedJourneyPlan.Visit> visits) {
        baseline = new SegmentedJourneyPlan(network, student, day, visits).getPlan();
        this.network = network;
        this.visits = Collections.unmodifiableList(new ArrayList<SegmentedJourneyPlan.Visit>(visits));
    }
    public CampusJourneyPlan getBaselinePlan() { return baseline; }
    LiveJourneyPlan(ElevatorNetwork network, SegmentedJourneyPlan baseline) {
        this.network = network; this.baseline = baseline.getPlan(); visits = baseline.intents();
    }
    ElevatorNetwork network() { return network; }
    List<SegmentedJourneyPlan.Visit> visits() { return visits; }
}
