package campusflow.io;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.CongestionLevel;
import campusflow.model.Path;
import campusflow.model.Schedule;
import campusflow.simulation.CongestionAnalyzer;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;

public class ReportGenerator {
    public File saveCsv(File outputDirectory, int timeMinutes, Campus campus, CongestionAnalyzer analyzer) throws IOException {
        return saveCsv(outputDirectory, "", timeMinutes, campus, analyzer);
    }

    public File saveCsv(File outputDirectory, String day, int timeMinutes, Campus campus, CongestionAnalyzer analyzer) throws IOException {
        if (!outputDirectory.exists()) {
            outputDirectory.mkdirs();
        }
        String prefix = day == null || day.isEmpty() ? "" : day + "_";
        File file = new File(outputDirectory, "result_" + prefix + Schedule.formatTime(timeMinutes).replace(':', '-') + ".csv");
        BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8));
        try {
            writer.write("day,time,targetType,target,count,capacity,level,bottleneck\n");
            for (Building building : campus.getBuildings()) {
                CongestionLevel level = analyzer.analyzeBuilding(building);
                writer.write(day + "," + Schedule.formatTime(timeMinutes) + ",BUILDING," + building.getName() + "," + building.getCurrentPeople() + "," + building.getCapacity() + "," + level.getCode() + ",false\n");
            }
            for (Path path : campus.getPaths()) {
                CongestionLevel level = analyzer.analyzePath(path);
                boolean bottleneck = analyzer.isBottleneck(path);
                writer.write(day + "," + Schedule.formatTime(timeMinutes) + ",PATH," + path.getName() + "," + path.getCurrentPeople() + "," + path.getCapacity() + "," + level.getCode() + "," + bottleneck + "\n");
            }
        } finally {
            writer.close();
        }
        return file;
    }
}
