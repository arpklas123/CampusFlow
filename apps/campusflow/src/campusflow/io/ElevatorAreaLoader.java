package campusflow.io;

import campusflow.model.Campus;
import campusflow.model.Elevator;
import campusflow.model.ElevatorAreaProfile;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** 명시적으로 선택한 면적 시나리오. 모든 등록 호기를 각각 지정해야 하며 기본값은 없다. */
public final class ElevatorAreaLoader {
    public static final String HEADER = "elevatorId,usable_area_m2,passenger_area_m2,max_occupancy_ratio,source";

    public Map<Elevator, ElevatorAreaProfile> load(File file, Campus campus) throws IOException {
        if (file == null || campus == null) throw new IllegalArgumentException("면적 파일과 등록 캠퍼스가 필요합니다.");
        Map<String, Elevator> registered = new LinkedHashMap<String, Elevator>();
        for (Elevator car : campus.getElevators()) registered.put(car.getId(), car);
        Map<Elevator, ElevatorAreaProfile> profiles = new LinkedHashMap<Elevator, ElevatorAreaProfile>();
        BufferedReader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8);
        int number = 0;
        boolean header = false;
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                number++;
                if (number == 1 && line.startsWith("\uFEFF")) line = line.substring(1);
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                if (!header) {
                    if (!HEADER.equals(line)) throw new IllegalArgumentException("면적 시나리오 헤더가 잘못되었습니다.");
                    header = true;
                    continue;
                }
                String[] row = DataLoader.splitCsvLine(line);
                if (row.length != 5) throw new IllegalArgumentException("면적 시나리오는 5개 열이 필요합니다.");
                Elevator car = registered.get(row[0]);
                if (car == null) throw new IllegalArgumentException("등록된 활성 호기가 아닙니다: " + row[0]);
                if (profiles.containsKey(car)) throw new IllegalArgumentException("면적 호기가 중복됩니다: " + row[0]);
                profiles.put(car, new ElevatorAreaProfile(Double.parseDouble(row[1]),
                        Double.parseDouble(row[2]), Double.parseDouble(row[3]), row[4]));
            }
            if (!header || profiles.isEmpty()) throw new IllegalArgumentException("면적 시나리오 행이 없습니다.");
            for (Elevator car : registered.values()) {
                if (!profiles.containsKey(car)) throw new IllegalArgumentException("면적 설정이 누락된 호기: " + car.getId());
            }
            return Collections.unmodifiableMap(profiles);
        } catch (IllegalArgumentException bad) {
            throw new IOException(file.getPath() + " " + Math.max(1, number) + "행: " + bad.getMessage(), bad);
        } finally {
            reader.close();
        }
    }
}
