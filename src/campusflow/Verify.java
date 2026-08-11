package campusflow;

import campusflow.io.DataLoader;
import campusflow.io.DataLoader.CampusData;
import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.Floor;
import campusflow.model.Link;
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
        SimulationEngine engine = new SimulationEngine(campus, data.getStudents());
        out.println("로딩 " + (System.currentTimeMillis() - started) + "ms");
        out.println("  건물 " + campus.getBuildings().size()
                + " / 층 " + campus.getFloors().size()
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

        long tickStart = System.currentTimeMillis();
        int ticks = 0;
        for (int minutes = engine.getDayStartMinutes();
             minutes < engine.getDayEndMinutes(); minutes += 10) {
            engine.snapshotAt("화", minutes);
            ticks++;
        }
        out.println("\n틱 " + ticks + "회 계산 " + (System.currentTimeMillis() - tickStart) + "ms"
                + " (평균 " + ((System.currentTimeMillis() - tickStart) / Math.max(1, ticks)) + "ms)");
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
