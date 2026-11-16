package campusflow.io;

import campusflow.model.Campus;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.WalkScenario;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class WalkScenarioLoader {
    public static final String DEFAULT_FILE = "data/walk_scenario.csv";

    public WalkScenario load(File file, Campus campus) throws IOException {
        Map<Link, WalkScenario.Profile> overrides = new HashMap<Link, WalkScenario.Profile>();
        Set<Link> seen = new HashSet<Link>();
        WalkScenario.Profile defaults = null;
        double window = -1;
        BufferedReader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8);
        int number = 0;
        boolean header = false;
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                number++;
                line = line.replace("\uFEFF", "").trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                if (!header) {
                    if (!line.equals("from,to,width_m,flow_per_m_s,source,window_minutes")) {
                        throw new IllegalArgumentException("시나리오 CSV 헤더가 잘못되었습니다.");
                    }
                    header = true;
                    continue;
                }
                String[] row = DataLoader.splitCsvLine(line);
                if (row.length != 6) throw new IllegalArgumentException("6개 열이 필요합니다.");
                double rowWindow = Double.parseDouble(row[5]);
                if (!Double.isFinite(rowWindow) || rowWindow <= 0 || rowWindow > 60
                        || (window > 0 && window != rowWindow)) {
                    throw new IllegalArgumentException("모든 행에 동일한 시간창(0분 초과 60분 이하)이 필요합니다.");
                }
                window = rowWindow;
                WalkScenario.Profile profile = new WalkScenario.Profile(
                        Double.parseDouble(row[2]), Double.parseDouble(row[3]), row[4]);
                if (row[0].equals("*") && row[1].equals("*")) {
                    if (defaults != null) throw new IllegalArgumentException("기본값이 중복되었습니다.");
                    defaults = profile;
                } else {
                    if (campus.getFloor(row[0]) == null || campus.getFloor(row[1]) == null) {
                        throw new IllegalArgumentException("등록된 보행로 양끝 층 ID가 필요합니다.");
                    }
                    Link link = campus.findLink(campus.getFloor(row[0]), campus.getFloor(row[1]));
                    if (link == null || link.getType() != LinkType.WALK) {
                        throw new IllegalArgumentException("등록된 보행로 양끝 층 ID가 필요합니다.");
                    }
                    if (!seen.add(link)) throw new IllegalArgumentException("보행로가 중복되었습니다(역방향 포함).");
                    overrides.put(link, profile);
                }
            }
            if (!header || window < 0) throw new IllegalArgumentException("시나리오 행이 없습니다.");
            for (Link link : campus.getLinks()) {
                if (link.getType() == LinkType.WALK && !overrides.containsKey(link) && defaults != null) {
                    overrides.put(link, defaults);
                }
            }
            return new WalkScenario(file.getName(), window, overrides);
        } catch (IllegalArgumentException failure) {
            throw new IOException(file.getPath() + " " + number + "행: " + failure.getMessage(), failure);
        } finally {
            reader.close();
        }
    }
}
