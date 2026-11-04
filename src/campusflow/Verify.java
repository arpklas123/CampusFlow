package campusflow;

import campusflow.io.DataLoader;
import campusflow.io.WalkScenarioLoader;
import campusflow.io.ElevatorLoader;
import campusflow.model.WalkScenario;
import campusflow.simulation.WalkMetrics;
import java.util.HashMap;
import java.util.Map;
import campusflow.io.DataLoader.CampusData;
import campusflow.model.Building;
import campusflow.model.Days;
import campusflow.model.Campus;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.Schedule;
import campusflow.simulation.CongestionAnalyzer;
import campusflow.simulation.Occupancy;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.SimulationSnapshot;

import java.io.File;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/**
 * GUI 없이 로딩과 시뮬레이션을 확인하는 콘솔 점검용 진입점.
 *
 * 헤드리스 환경에서 돌려볼 수 있어야 해서 별도로 둔다.
 *
 * <pre>java -cp out campusflow.Verify</pre>
 */
public class Verify {
    public static void main(String[] args) throws Exception {
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8.name());

        long started = System.currentTimeMillis();
        CampusData data = new DataLoader().load(new File(DataLoader.DEFAULT_DIRECTORY));
        Campus campus = data.getCampus();
        new ElevatorLoader().load(new File(args.length > 0 ? args[0]
                : ElevatorLoader.DEFAULT_FILE), campus);
        SimulationEngine engine = new SimulationEngine(campus, data.getStudents());
        out.println("로딩 " + (System.currentTimeMillis() - started) + "ms");
        out.println("  장소(실외 포함) " + campus.getBuildings().size()
                + " / 경로 노드 " + campus.getFloors().size()
                + " / 간선 " + campus.getLinks().size()
                + " / 학생 " + data.getStudents().size());
        out.println("  시간대 " + Schedule.formatTime(engine.getDayStartMinutes())
                + " ~ " + Schedule.formatTime(engine.getDayEndMinutes()));

        // 순수성 — 같은 시각을 두 번 계산하면 결과가 같아야 한다.
        SimulationSnapshot first = engine.snapshotAt("월", 14 * 60 + 30);
        SimulationSnapshot second = engine.snapshotAt("월", 14 * 60 + 30);
        boolean identical = first.getInClassCount() == second.getInClassCount()
                && first.getMovingCount() == second.getMovingCount()
                && first.getOccupancy().getTotalOnFloors() == second.getOccupancy().getTotalOnFloors()
                && first.getOccupancy().getTotalOnLinks() == second.getOccupancy().getTotalOnLinks();
        out.println("\n순수성 검사(월 14:30 두 번 계산): " + (identical ? "동일" : "불일치!"));

        // 되감기 — 앞으로 갔다 돌아와도 같아야 한다.
        engine.snapshotAt("화", 10 * 60 + 30);
        SimulationSnapshot again = engine.snapshotAt("월", 14 * 60 + 30);
        out.println("되감기 검사: "
                + (again.getInClassCount() == first.getInClassCount() ? "동일" : "불일치!"));

        report(out, engine, campus, "월", 14 * 60 + 30);
        report(out, engine, campus, "화", 10 * 60 + 30);
        report(out, engine, campus, "목", 9 * 60 + 25);   // 1교시 직전 쉬는시간

        checkConnectivity(out, engine, campus);
        sweepStairs(out, engine, campus);

        long tickStart = System.currentTimeMillis();
        int ticks = 0;
        for (int minutes = engine.getDayStartMinutes();
             minutes < engine.getDayEndMinutes(); minutes += 10) {
            engine.snapshotAt("화", minutes);
            ticks++;
        }
        out.println("\n틱 " + ticks + "회 계산 " + (System.currentTimeMillis() - tickStart) + "ms"
                + " (평균 " + ((System.currentTimeMillis() - tickStart) / Math.max(1, ticks)) + "ms)");
        verifyScenario(out, data);
    }

    private static void verifyScenario(PrintStream out, CampusData data) throws Exception {
        WalkScenario scenario = new WalkScenarioLoader().load(new File(WalkScenarioLoader.DEFAULT_FILE), data.getCampus());
        long started = System.currentTimeMillis();
        SimulationEngine queued = new SimulationEngine(data.getCampus(), data.getStudents(), scenario);
        long built = System.currentTimeMillis() - started;
        int peak = 0, peakMinute = 0, ticks = 0;
        String peakDay = "";
        for (String day : Days.all()) for (int minute = queued.getDayStartMinutes(); minute <= queued.getDayEndMinutes(); minute++) {
            SimulationSnapshot snapshot = queued.snapshotAt(day, minute);
            int queues = snapshot.getOccupancy().getTotalQueued();
            if (queues > peak) { peak = queues; peakDay = day; peakMinute = minute; }
            if (snapshot.getMovingCount() != snapshot.getOccupancy().getTotalOnLinks() + queues
                    || snapshot.getWaitingCount() + snapshot.getInClassCount() != snapshot.getOccupancy().getTotalOnFloors()
                    || snapshot.getMovingCount() + snapshot.getWaitingCount() + snapshot.getInClassCount() > data.getStudents().size()) {
                throw new IllegalStateException("시나리오 인원 보존 실패: " + day + " " + minute);
            }
            ticks++;
        }
        out.println("\n시나리오 전수 " + ticks + "회: 인원 보존 통과 · 사전 계산 " + built + "ms · 전체 "
                + (System.currentTimeMillis() - started) + "ms");
        out.println("  최대 진입 대기 " + peak + "명 · " + peakDay + " " + Schedule.formatTime(peakMinute));
        for (Map.Entry<Link, WalkMetrics> entry : queued.snapshotAt(peakDay, peakMinute).getWalkMetrics().entrySet()) {
            if (entry.getValue().queued >= 20) out.println("  " + entry.getKey().getName() + " · 대기 " + entry.getValue().queued
                    + "명 · 현재 최장 " + Math.round(entry.getValue().longestWaitSeconds) + "초");
        }
        for (double factor : new double[] {0.5, 2.0}) {
            Map<Link, WalkScenario.Profile> profiles = new HashMap<Link, WalkScenario.Profile>();
            for (Link link : data.getCampus().getLinks()) {
                WalkScenario.Profile profile = scenario.get(link);
                if (profile != null) profiles.put(link, new WalkScenario.Profile(profile.width,
                        profile.flowPerMeterSecond * factor, "민감도 가정"));
            }
            SimulationEngine variant = new SimulationEngine(data.getCampus(), data.getStudents(),
                    new WalkScenario("민감도", scenario.getWindowMinutes(), profiles));
            int max = 0;
            for (int time = variant.getDayStartMinutes(); time <= variant.getDayEndMinutes(); time++) {
                max = Math.max(max, variant.snapshotAt("화", time).getOccupancy().getTotalQueued());
            }
            out.println("  처리율 " + factor + "배 시나리오 · 화요일 최대 대기 " + max + "명 (현장 검증 아님)");
        }
    }

    /**
     * 주간 전체를 1분 단위로 훑어 간선별 최대 동시 점유를 찾는다.
     *
     * 이동이 몇 분 안에 끝나므로 10분 간격 표본으로는 피크를 놓친다.
     */
    private static void sweepStairs(PrintStream out, SimulationEngine engine, Campus campus) {
        java.util.Map<Link, Integer> peak = new java.util.HashMap<Link, Integer>();
        java.util.Map<Link, String> peakAt = new java.util.HashMap<Link, String>();
        int maxMoving = 0;
        String maxMovingAt = "-";

        for (String day : Days.all()) {
            for (int minutes = engine.getDayStartMinutes();
                 minutes <= engine.getDayEndMinutes(); minutes++) {
                SimulationSnapshot snapshot = engine.snapshotAt(day, minutes);
                if (snapshot.getMovingCount() > maxMoving) {
                    maxMoving = snapshot.getMovingCount();
                    maxMovingAt = day + " " + Schedule.formatTime(minutes);
                }
                for (Link link : campus.getLinks()) {
                    int count = snapshot.getOccupancy().getLinkCount(link);
                    Integer best = peak.get(link);
                    if (best == null || count > best) {
                        peak.put(link, count);
                        peakAt.put(link, day + " " + Schedule.formatTime(minutes));
                    }
                }
            }
        }

        java.util.List<Link> ordered = new java.util.ArrayList<Link>(peak.keySet());
        java.util.Collections.sort(ordered, new java.util.Comparator<Link>() {
            @Override
            public int compare(Link a, Link b) {
                return Integer.compare(peak.get(b), peak.get(a));
            }
        });

        out.println("\n=== 간선별 주간 최대 동시 점유 (1분 단위 전수 조사) ===");
        out.println("  최대 동시 이동 " + maxMoving + "명 (" + maxMovingAt + ")");

        // 용량 0 은 '미정'이다 (보도 간선 — 이슈 #8). 초과 판정에서 뺀다.
        int over = 0;
        int measured = 0;
        int elevatorLinks = 0;
        for (Link link : ordered) {
            if (link.getType() == LinkType.ELEVATOR) { elevatorLinks++; continue; }
            if (link.getCapacity() <= 0) continue;
            measured++;
            if (peak.get(link) > link.getCapacity()) over++;
        }
        out.println("  정원 초과 간선 " + over + "/" + measured + "개"
                + "  (용량 미정 " + (ordered.size() - measured - elevatorLinks) + "개 제외"
                + (elevatorLinks == 0 ? "" : " · 엘리베이터 수요 간선 " + elevatorLinks + "개 별도") + ")");

        // 보도와 계단을 나눠 본다. 등교 동선이 들어오면서 보도 통행량이 계단을
        // 압도해, 한 목록으로 두면 계단 병목이 묻힌다.
        printTop(out, ordered, peak, peakAt, LinkType.STAIR, "계단", 6);
        printTop(out, ordered, peak, peakAt, LinkType.WALK, "보도", 6);
    }

    private static void printTop(PrintStream out, java.util.List<Link> ordered,
                                 java.util.Map<Link, Integer> peak,
                                 java.util.Map<Link, String> peakAt,
                                 LinkType type, String label, int limit) {
        out.println("  [" + label + "]");
        int shown = 0;
        for (Link link : ordered) {
            if (link.getType() != type) continue;
            int count = peak.get(link);
            if (link.getCapacity() <= 0) {
                out.println(String.format("    %-24s %4d/  -    미정  %s",
                        link.getName(), count, peakAt.get(link)));
            } else {
                out.println(String.format("    %-24s %4d/%-4d %4d%%  %s",
                        link.getName(), count, link.getCapacity(),
                        Math.round(count * 100.0 / link.getCapacity()), peakAt.get(link)));
            }
            if (++shown >= limit) break;
        }
    }

    /**
     * 층 그래프가 하나로 이어져 있는지, 건물 간 경로가 실제로 나오는지 확인한다.
     *
     * 보도 간선이 들어오기 전에는 건물별 11개 조각으로 끊겨 있어 건물 간 경로가
     * 빈 리스트였다 (이슈 #8).
     */
    private static void checkConnectivity(PrintStream out, SimulationEngine engine,
                                          Campus campus) {
        out.println("\n=== 그래프 연결성 ===");

        java.util.List<Floor> floors = campus.getFloors();
        java.util.Set<Floor> reached = new java.util.HashSet<Floor>();
        java.util.Deque<Floor> pending = new java.util.ArrayDeque<Floor>();
        pending.add(floors.get(0));
        reached.add(floors.get(0));
        while (!pending.isEmpty()) {
            Floor current = pending.removeFirst();
            for (Link link : campus.getAdjacentLinks(current)) {
                Floor next = link.getFrom().equals(current) ? link.getTo() : link.getFrom();
                if (reached.add(next)) pending.addLast(next);
            }
        }
        out.println("  연결 요소 크기 " + reached.size() + "/" + floors.size()
                + (reached.size() == floors.size() ? "  — 하나로 이어짐" : "  — 끊긴 층 있음!"));

        String[][] samples = {
                { "본관-3F", "공학-5F" },
                { "인문-B1F", "보건-4F" },
                { "체육-2F", "원화-6F" },
        };
        for (int i = 0; i < samples.length; i++) {
            Floor from = campus.getFloor(samples[i][0]);
            Floor to = campus.getFloor(samples[i][1]);
            if (from == null || to == null) continue;
            java.util.List<Link> route = engine.getRouteFinder().toLinks(
                    engine.getRouteFinder().findRoute(from, to));
            if (route.isEmpty()) {
                out.println("  " + samples[i][0] + " → " + samples[i][1] + "   경로 없음!");
                continue;
            }
            double distance = 0;
            StringBuilder steps = new StringBuilder();
            for (Link link : route) {
                distance += link.getDistance();
                if (steps.length() > 0) steps.append(" · ");
                steps.append(link.getType().getDescription());
            }
            out.println(String.format("  %-9s → %-9s %d구간 %4.0fm   %s",
                    samples[i][0], samples[i][1], route.size(), distance, steps));
        }
    }

    private static void report(PrintStream out, SimulationEngine engine,
                               Campus campus, String day, int minutes) {
        SimulationSnapshot snapshot = engine.snapshotAt(day, minutes);
        Occupancy occupancy = snapshot.getOccupancy();
        CongestionAnalyzer analyzer = engine.getCongestionAnalyzer();

        out.println("\n=== " + day + " " + Schedule.formatTime(minutes)
                + " — 수업 " + snapshot.getInClassCount()
                + "명 / 이동 " + snapshot.getMovingCount() + "명 ===");

        int buildingHigh = 0;
        for (Building building : campus.getBuildings()) {
            if (analyzer.getBuildingRatio(building, occupancy) >= 0.80) buildingHigh++;
        }
        int floorHigh = 0;
        Floor worst = null;
        double worstRatio = -1;
        for (Floor floor : campus.getFloors()) {
            double ratio = analyzer.getFloorRatio(floor, occupancy);
            if (ratio >= 0.80) floorHigh++;
            if (ratio > worstRatio) {
                worstRatio = ratio;
                worst = floor;
            }
        }
        out.println("  건물 단위 HIGH " + buildingHigh + " / 층 단위 HIGH " + floorHigh);
        if (worst != null && occupancy.getFloorCount(worst) > 0) {
            out.println("  최고 점유 층  " + worst.getId() + " "
                    + occupancy.getFloorCount(worst) + "/" + worst.getCapacity()
                    + " (" + Math.round(worstRatio * 100) + "%)");
        }

        int shown = 0;
        for (Link link : snapshot.getBottlenecks()) {
            out.println("  병목  " + link.getName() + " " + occupancy.getLinkCount(link)
                    + "/" + link.getCapacity()
                    + " (" + Math.round(analyzer.getLinkRatio(link, occupancy) * 100) + "%)");
            if (++shown >= 5) break;
        }
    }
}
