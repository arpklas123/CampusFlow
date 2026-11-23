package campusflow.io;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.Elevator;
import campusflow.model.ElevatorLink;
import campusflow.model.Floor;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 등록 사양과 사용자가 선택한 시나리오를 읽는다. 활성 행은 모든 입력이 명시돼야 한다. */
public final class ElevatorLoader {
    public static final String DEFAULT_FILE = "data/elevator_scenario.csv";
    public static final String HEADER = "elevatorId,buildingId,stops,capacity,speed,floorHeight,waitSeconds,doorSeconds,enabled,source";

    public void load(File file, Campus campus) throws IOException {
        List<Elevator> additions = new ArrayList<Elevator>();
        Set<String> ids = new HashSet<String>();
        for (Elevator elevator : campus.getElevators()) ids.add(elevator.getId());
        BufferedReader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8);
        int lineNumber = 0;
        boolean header = false;
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                line = line.trim();
                if (lineNumber == 1 && line.startsWith("\uFEFF")) line = line.substring(1);
                if (line.isEmpty() || line.startsWith("#")) continue;
                if (!header) {
                    if (!HEADER.equals(line)) throw invalid(file, lineNumber, "엘리베이터 설정 헤더 형식이 맞지 않습니다.");
                    header = true;
                    continue;
                }
                try {
                    String[] values = DataLoader.splitCsvLine(line);
                    if (values.length != 10) throw new IllegalArgumentException("엘리베이터 설정은 10칸이어야 합니다.");
                    if (values[0].isEmpty() || !ids.add(values[0])) {
                        throw new IllegalArgumentException("엘리베이터 번호가 없거나 중복됩니다: " + values[0]);
                    }
                    if (!"true".equals(values[8]) && !"false".equals(values[8])) {
                        throw new IllegalArgumentException("enabled는 true 또는 false이어야 합니다.");
                    }
                    if (values[9].isEmpty()) throw new IllegalArgumentException("등록 자료와 시나리오의 근거가 필요합니다.");
                    if ("false".equals(values[8])) continue;
                    Building building = campus.getBuilding(values[1]);
                    if (building == null || values[1].isEmpty()) throw new IllegalArgumentException("대응 건물이 없습니다: " + values[1]);
                    List<Floor> stops = new ArrayList<Floor>();
                    for (String label : values[2].split(";", -1)) {
                        Floor floor = campus.getFloor(building.getName() + "-" + label + "F");
                        if (floor == null || floor.getBuilding() != building) {
                            throw new IllegalArgumentException("등록된 정차 층이 없습니다: " + label);
                        }
                        stops.add(floor);
                    }
                    Elevator elevator = new Elevator(values[0], stops,
                            Integer.parseInt(values[3]), Double.parseDouble(values[4]),
                            Double.parseDouble(values[5]), Double.parseDouble(values[6]),
                            Double.parseDouble(values[7]), values[9]);
                    // 전체 행을 읽기 전에 Campus를 변경하지 않는다.
                    for (int i = 0; i < stops.size(); i++) {
                        for (int j = i + 1; j < stops.size(); j++) new ElevatorLink(elevator, stops.get(i), stops.get(j));
                    }
                    additions.add(elevator);
                } catch (IllegalArgumentException bad) {
                    throw invalid(file, lineNumber, bad.getMessage());
                }
            }
            if (!header) throw invalid(file, Math.max(1, lineNumber), "엘리베이터 설정 헤더가 없습니다.");
        } finally {
            reader.close();
        }
        for (Elevator elevator : additions) campus.addElevator(elevator);
    }

    private IllegalArgumentException invalid(File file, int line, String message) {
        return new IllegalArgumentException(file.getName() + " " + line + "행: " + message);
    }
}
