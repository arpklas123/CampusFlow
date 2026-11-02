package campusflow.io;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.CongestionLevel;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.Schedule;
import campusflow.simulation.CongestionAnalyzer;
import campusflow.simulation.Occupancy;
import campusflow.simulation.SimulationSnapshot;
import campusflow.simulation.WalkMetrics;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;

/**
 * 한 시점의 혼잡도를 CSV로 저장한다.
 *
 * 건물·층·간선을 한 파일에 담고 {@code targetType} 으로 구분한다.
 */
public class ReportGenerator {
    public File save(File outputDirectory, SimulationSnapshot snapshot,
                     Campus campus, CongestionAnalyzer analyzer) throws IOException {
        if (!outputDirectory.exists() && !outputDirectory.mkdirs()) {
            throw new IOException("결과 폴더를 만들 수 없습니다: " + outputDirectory.getPath());
        }

        String time = Schedule.formatTime(snapshot.getTimeMinutes());
        File file = new File(outputDirectory,
                "result_" + snapshot.getDay() + "_" + time.replace(':', '-') + ".csv");

        Occupancy occupancy = snapshot.getOccupancy();
        BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8));
        try {
            writer.write("day,time,targetType,target,count,capacity,ratio,level,bottleneck,scenario,width_m,density_per_m2,demand_forward_per_min,demand_reverse_per_min,flow_capacity_per_min,queued,oldest_wait_seconds,admitted_delay_seconds,walk_status,source\n");

            for (Building building : campus.getBuildings()) {
                int count = occupancy.getBuildingCount(building);
                double ratio = analyzer.getBuildingRatio(building, occupancy);
                writeRow(writer, snapshot.getDay(), time, "BUILDING", building.getName(),
                        count, building.getCapacity(), ratio, analyzer.toLevel(ratio), false, snapshot, null);
            }
            for (Floor floor : campus.getFloors()) {
                int count = occupancy.getFloorCount(floor);
                double ratio = analyzer.getFloorRatio(floor, occupancy);
                writeRow(writer, snapshot.getDay(), time, "FLOOR", floor.getId(),
                        count, floor.getCapacity(), ratio, analyzer.toLevel(ratio), false, snapshot, null);
            }
            for (Link link : campus.getLinks()) {
                int count = occupancy.getLinkCount(link);
                double ratio = analyzer.getLinkRatio(link, occupancy);
                writeRow(writer, snapshot.getDay(), time, link.getType().name(), link.getName(),
                        count, link.getCapacity(), ratio, analyzer.toLevel(ratio),
                        analyzer.isBottleneck(link, occupancy), snapshot, snapshot.getWalkMetrics(link));
            }
            for (Floor floor : campus.getFloors()) {
                if (occupancy.getQueuedAt(floor) > 0) writeRow(writer, snapshot.getDay(), time, "QUEUE", floor.getId(),
                        occupancy.getQueuedAt(floor), 0, 0, CongestionLevel.LOW, false, snapshot, null);
            }
        } finally {
            writer.close();
        }
        return file;
    }

    private void writeRow(BufferedWriter writer, String day, String time, String type,
                          String target, int count, int capacity, double ratio,
                          CongestionLevel level, boolean bottleneck, SimulationSnapshot snapshot,
                          WalkMetrics metrics) throws IOException {
        writer.write(day + "," + time + "," + type + "," + escape(target) + ","
                + count + "," + capacity + "," + (metrics == null ? String.format(java.util.Locale.ROOT, "%.3f", ratio) : "") + ","
                + (metrics == null ? level.getCode() : "") + "," + (metrics == null ? bottleneck : "")
                + "," + escape(snapshot.getScenarioLabel()));
        if (metrics == null) writer.write(",,,,,,,,,,\n");
        else writer.write("," + number(metrics.width > 0 ? metrics.width : Double.NaN) + "," + number(metrics.density)
                + "," + number(metrics.forwardDemand) + "," + number(metrics.reverseDemand)
                + "," + number(metrics.capacity > 0 ? metrics.capacity : Double.NaN) + "," + metrics.queued
                + "," + number(metrics.longestWaitSeconds) + "," + number(metrics.admittedDelaySeconds)
                + "," + escape(metrics.getStatus()) + "," + escape(metrics.source) + "\n");
    }

    private static String number(double value) { return Double.isFinite(value) ? Double.toString(value) : ""; }

    /**
     * CSV 이스케이프.
     *
     * 교과목명과 강의실 이름에 쉼표가 들어갈 수 있어 반드시 거쳐야 한다.
     *
     * 상태를 쓰지 않는 순수 함수라 {@code static} 이다. {@link DataLoader#splitCsvLine}
     * 과 짝이 맞아야 하므로 왕복 검사에서 직접 부른다.
     */
    public static String escape(String value) {
        if (value == null) return "";
        boolean needsQuotes = value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0;
        if (!needsQuotes) return value;
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
