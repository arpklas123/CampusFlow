package campusflow.test;

import campusflow.io.DataLoader;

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
