package campusflow.io;

import campusflow.model.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/** 자동 그룹/시간 추정 없이 모든 활성 호기의 사건 실행 입력을 읽는다. */
public final class ElevatorEventLoader {
    public static final String DEFAULT_FILE = "data/elevator_event_scenario.csv";
    public static final String HEADER = "elevatorId,groupId,initialFloorId,start_seconds,open_seconds,close_seconds,boarding_seconds,alighting_seconds,up_weight,down_weight,expected_wait_seconds,departure_lead_seconds,source";

    public List<ElevatorEventProfile> load(File file, Campus campus) throws IOException {
        Map<String, Elevator> cars = new LinkedHashMap<String, Elevator>();
        for (Elevator car : campus.getElevators()) cars.put(car.getId(), car);
        Set<String> seen = new HashSet<String>();
        List<ElevatorEventProfile> profiles = new ArrayList<ElevatorEventProfile>();
        int number = 0;
        boolean header = false;
        try (BufferedReader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                number++;
                if (number == 1 && line.startsWith("\uFEFF")) line = line.substring(1);
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                if (!header) {
                    if (!HEADER.equals(line)) throw new IllegalArgumentException("사건 운행 CSV 헤더가 잘못되었습니다.");
                    header = true; continue;
                }
                String[] row = DataLoader.splitCsvLine(line);
                if (row.length != 13) throw new IllegalArgumentException("13개 열이 필요합니다.");
                Elevator car = cars.get(row[0]);
                if (car == null || !seen.add(row[0])) throw new IllegalArgumentException("미등록 또는 중복 호기: " + row[0]);
                double[] values = new double[9];
                for (int i = 0; i < values.length; i++) values[i] = Double.parseDouble(row[i + 3]);
                profiles.add(new ElevatorEventProfile(car, campus.getFloor(row[2]), row[1],
                        values[0], values[1], values[2], values[3], values[4], values[5], values[6], values[7], values[8], row[12]));
            }
            if (!header || profiles.isEmpty() || seen.size() != cars.size()) {
                throw new IllegalArgumentException("모든 활성 호기의 사건 운행 입력을 명시하세요.");
            }
        } catch (IllegalArgumentException failure) {
            throw new IOException(file.getPath() + " " + Math.max(1, number) + "행: " + failure.getMessage(), failure);
        }
        return Collections.unmodifiableList(profiles);
    }
}
