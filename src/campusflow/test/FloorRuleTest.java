package campusflow.test;

import campusflow.io.DataLoader;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 층 판별 규칙 — 강의실 호수의 첫 숫자가 층이다.
 *
 * 규칙 자체는 {@code tools/extract.py} 가 구현하고 있고 런타임 Java 코드에는
 * 없다. 그래서 여기서는 규칙을 한 번 더 적어 두고 산출물 {@code rooms.csv} 전수와
 * 대조한다. 추출 쪽 규칙이 바뀌면 두 구현이 어긋나면서 걸린다.
 *
 * <pre>
 *   본관 619  → 6층       공학 306A → 3층 (A 는 분할 강의실 접미사)
 *   인문 B129 → 지하1층    자연 B205 → 지하2층
 * </pre>
 */
public class FloorRuleTest implements TestSuite {
    private static final int SHOWN_FAILURES = 5;

    public String getName() {
        return "층 판별 규칙 (rooms.csv 전수)";
    }

    public void run(Assertions check) throws IOException {
        // 문서에 적힌 대표 케이스부터.
        check.same("619 는 6층", "6", floorOf("619"));
        check.same("306A 는 3층", "3", floorOf("306A"));
        check.same("102G 는 1층", "1", floorOf("102G"));
        check.same("B129 는 지하1층", "B1", floorOf("B129"));
        check.same("B205 는 지하2층", "B2", floorOf("B205"));
        check.same("한 자리 호수", "7", floorOf("7"));

        List<String[]> rooms = readCsv("rooms.csv");
        check.truth("rooms.csv 가 비어 있지 않다", !rooms.isEmpty());

        int mismatched = 0;
        for (String[] row : rooms) {
            check.counted();
            String floorId = row[0];
            String building = row[1];
            String room = row[2];
            String expected = building + "-" + floorOf(room) + "F";
            if (expected.equals(floorId)) {
                continue;
            }
            mismatched++;
            if (mismatched <= SHOWN_FAILURES) {
                check.recordFailure("층 판별 어긋남 — " + building + " " + room
                        + " 기대 " + expected + " 실제 " + floorId);
            }
        }
        if (mismatched > SHOWN_FAILURES) {
            check.recordFailure("… 층 판별 어긋남 " + (mismatched - SHOWN_FAILURES) + "건 더 있음");
        }
    }

    /** 호수에서 층 라벨을 뽑는다. 지하는 {@code B1}, {@code B2} 처럼 접두사를 붙인다. */
    private String floorOf(String room) {
        String text = room.trim();
        boolean basement = text.startsWith("B") || text.startsWith("b");
        if (basement) {
            text = text.substring(1);
        }
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch >= '0' && ch <= '9') {
                return (basement ? "B" : "") + ch;
            }
        }
        return "?";
    }

    private List<String[]> readCsv(String name) throws IOException {
        File file = new File(DataLoader.DEFAULT_DIRECTORY, name);
        List<String[]> rows = new ArrayList<String[]>();
        BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8));
        try {
            String line;
            boolean first = true;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                if (first) {
                    first = false;
                    continue;
                }
                rows.add(DataLoader.splitCsvLine(line));
            }
        } finally {
            reader.close();
        }
        return rows;
    }
}
