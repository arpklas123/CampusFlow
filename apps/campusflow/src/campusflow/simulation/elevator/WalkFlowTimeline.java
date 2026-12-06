package campusflow.simulation.elevator;

import campusflow.model.Campus;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.WalkScenario;
import campusflow.simulation.WalkMetrics;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 공통 사건 완료 후 동결한 보행 시계열. 조회가 진입 예약/차량 상태를 변경하지 않는다. */
final class WalkFlowTimeline {
    private final WalkScenario scenario;
    private final Map<Link, Index> indices;
    WalkFlowTimeline(Campus campus, WalkScenario scenario, Map<String, List<CampusElevatorSimulation.Journey>> journeys) {
        this.scenario = scenario;
        Map<Link, List<CampusElevatorSimulation.Step>> rows = new LinkedHashMap<Link, List<CampusElevatorSimulation.Step>>();
        for (Link link : campus.getLinks()) if (link.getType() == LinkType.WALK) rows.put(link, new ArrayList<CampusElevatorSimulation.Step>());
        for (List<CampusElevatorSimulation.Journey> list : journeys.values()) {
            for (CampusElevatorSimulation.Journey journey : list) {
                for (CampusElevatorSimulation.Step step : journey.getSteps()) {
                    if (step.getLink().getType() == LinkType.WALK) rows.get(step.getLink()).add(step);
                }
            }
        }
        Map<Link, Index> built = new LinkedHashMap<Link, Index>();
        for (Map.Entry<Link, List<CampusElevatorSimulation.Step>> row : rows.entrySet()) built.put(row.getKey(), new Index(row.getKey(), row.getValue()));
        indices = Collections.unmodifiableMap(built);
    }
    Map<Link, WalkMetrics> snapshotAtSeconds(double seconds) {
        if (!Double.isFinite(seconds) || seconds < 0) throw new IllegalArgumentException("보행 조회 시각을 확인하세요.");
        Map<Link, WalkMetrics> result = new LinkedHashMap<Link, WalkMetrics>();
        double window = scenario.getWindowMinutes() * 60;
        double left = seconds - window;
        for (Map.Entry<Link, Index> entry : indices.entrySet()) {
            Index index = entry.getValue(); Link link = entry.getKey();
            int entered = count(index.entered, seconds), exited = count(index.exited, seconds);
            int queuedFrom = count(index.forward, seconds) - count(index.enterForward, seconds);
            int queuedTo = count(index.reverse, seconds) - count(index.enterReverse, seconds);
            int admittedStart = count(index.entered, left);
            double meanDelay = 0;
            for (int i = admittedStart; i < entered; i++) {
                CampusElevatorSimulation.Step step = index.byEnter.get(i);
                double delay = step.getEnteredSeconds() - step.getRequestedSeconds();
                meanDelay += (delay - meanDelay) / (i - admittedStart + 1);
            }
            double longest = queuedFrom + queuedTo == 0 ? 0 : seconds - index.requests[entered];
            result.put(link, new WalkMetrics(link, scenario.get(link), entered - exited,
                    rate(index.forward, left, seconds, window), rate(index.reverse, left, seconds, window),
                    (entered - admittedStart) * 60.0 / window, queuedFrom, queuedTo, longest, meanDelay));
        }
        return Collections.unmodifiableMap(result);
    }
    private static double rate(double[] times, double left, double right, double window) {
        return (count(times, right) - count(times, left)) * 60.0 / window;
    }
    private static int count(double[] times, double value) {
        int low = 0, high = times.length;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (times[middle] <= value) low = middle + 1; else high = middle;
        }
        return low;
    }
    private static double[] array(List<Double> values) {
        double[] result = new double[values.size()];
        for (int i = 0; i < values.size(); i++) result[i] = values.get(i);
        Arrays.sort(result); return result;
    }
    private static final class Index {
        final double[] requests, entered, exited, forward, reverse, enterForward, enterReverse;
        final List<CampusElevatorSimulation.Step> byEnter;
        Index(Link link, List<CampusElevatorSimulation.Step> rows) {
            List<Double> req = new ArrayList<Double>(), ent = new ArrayList<Double>(), ext = new ArrayList<Double>();
            List<Double> fwd = new ArrayList<Double>(), rev = new ArrayList<Double>();
            List<Double> entFwd = new ArrayList<Double>(), entRev = new ArrayList<Double>();
            for (CampusElevatorSimulation.Step step : rows) {
                req.add(step.getRequestedSeconds()); ent.add(step.getEnteredSeconds()); ext.add(step.getExitedSeconds());
                if (step.getFrom() == link.getFrom()) { fwd.add(step.getRequestedSeconds()); entFwd.add(step.getEnteredSeconds()); }
                else { rev.add(step.getRequestedSeconds()); entRev.add(step.getEnteredSeconds()); }
            }
            requests = array(req); entered = array(ent); exited = array(ext);
            forward = array(fwd); reverse = array(rev); enterForward = array(entFwd); enterReverse = array(entRev);
            List<CampusElevatorSimulation.Step> sorted = new ArrayList<CampusElevatorSimulation.Step>(rows);
            Collections.sort(sorted, new Comparator<CampusElevatorSimulation.Step>() {
                public int compare(CampusElevatorSimulation.Step a, CampusElevatorSimulation.Step b) {
                    return Double.compare(a.getEnteredSeconds(), b.getEnteredSeconds());
                }
            });
            byEnter = Collections.unmodifiableList(sorted);
        }
    }
}
