package campusflow.test;

import campusflow.io.DataLoader;
import campusflow.io.ReportGenerator;

/**
 * CSV 한 줄 나누기.
 *
 * 교과목명에 쉼표가 들어갈 수 있어 인용부호 처리가 필요하다.
 * {@code ReportGenerator} 가 쓰는 이스케이프와 짝이 맞아야 한다.
 */
public class CsvTest implements TestSuite {
    public String getName() {
        return "CSV 파싱 (DataLoader.splitCsvLine)";
    }

    public void run(Assertions check) {
        expect(check, "단순", "a,b,c", new String[] { "a", "b", "c" });
        expect(check, "공백 제거", " a , b ", new String[] { "a", "b" });
        expect(check, "빈 칸", "a,,c", new String[] { "a", "", "c" });
        expect(check, "끝이 빈 칸", "a,b,", new String[] { "a", "b", "" });
        expect(check, "칸 하나", "a", new String[] { "a" });

        expect(check, "인용부호 안 쉼표", "a,\"b,c\",d",
                new String[] { "a", "b,c", "d" });
        expect(check, "교과목명에 쉼표", "본관-3F,본관,619,\"자료구조,알고리즘\"",
                new String[] { "본관-3F", "본관", "619", "자료구조,알고리즘" });
        expect(check, "전체가 인용부호", "\"a,b\"", new String[] { "a,b" });

        // 실제 데이터 형태
        expect(check, "링크 행", "WALK,본관-1F,원화-1F,184,0",
                new String[] { "WALK", "본관-1F", "원화-1F", "184", "0" });
        expect(check, "지하층 id", "자연-B2F,B05,B2,70,2",
                new String[] { "자연-B2F", "B05", "B2", "70", "2" });

        roundTrip(check);
    }

    /**
     * {@code ReportGenerator.escape} 로 쓴 값을 {@code splitCsvLine} 으로 되읽으면
     * 원본이 그대로 나와야 한다.
     *
     * 이 클래스의 javadoc 이 "짝이 맞아야 한다"고 적어 놓고도 정작 짝을 검사하는
     * 케이스가 없었다. 그 사이에 결함이 살아 있었다 — 두 함수를 따로 보면 각각
     * 멀쩡해 보이므로 이어 붙여야만 드러난다 (docs/DEFECTS.md 결함 2).
     */
    private void roundTrip(Assertions check) {
        String[] originals = {
                "본관-3F",
                "자료구조,알고리즘",
                "자료\"구조",
                "그는 \"안녕\" 했다",
                "따옴표\"와,쉼표",
                "\"전체가 인용부호\"",
                "",
        };
        for (String original : originals) {
            String line = "앞," + ReportGenerator.escape(original) + ",뒤";
            String[] parsed = DataLoader.splitCsvLine(line);
            if (parsed.length != 3) {
                check.fail("왕복 칸 수 어긋남 — \"" + original + "\" → " + parsed.length + "칸");
                continue;
            }
            check.same("왕복: " + original, original, parsed[1]);
            check.same("왕복 앞 칸 보존: " + original, "앞", parsed[0]);
            check.same("왕복 뒤 칸 보존: " + original, "뒤", parsed[2]);
        }
    }

    private void expect(Assertions check, String label, String line, String[] expected) {
        String[] actual = DataLoader.splitCsvLine(line);
        if (actual.length != expected.length) {
            check.fail(label + " — 칸 수 기대 " + expected.length + " 실제 " + actual.length
                    + " (" + join(actual) + ")");
            return;
        }
        for (int i = 0; i < expected.length; i++) {
            check.same(label + " [" + i + "]", expected[i], actual[i]);
        }
    }

    private String join(String[] values) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            if (i > 0) text.append(" | ");
            text.append(values[i]);
        }
        return text.toString();
    }
}
