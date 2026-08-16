package campusflow.test;

import java.util.ArrayList;
import java.util.List;

/**
 * 검사 결과를 모으는 그릇.
 *
 * 첫 실패에서 멈추지 않는다. 한 번 돌려서 어디가 깨졌는지 전부 보는 편이
 * 데이터 회귀를 다룰 때 낫기 때문이다.
 */
public class Assertions {
    private final List<String> failures = new ArrayList<String>();
    private int total;

    public void same(String label, String expected, String actual) {
        total++;
        if (expected == null ? actual == null : expected.equals(actual)) return;
        fail(label + " — 기대 \"" + expected + "\" 실제 \"" + actual + "\"");
    }

    public void same(String label, int expected, int actual) {
        total++;
        if (expected == actual) return;
        fail(label + " — 기대 " + expected + " 실제 " + actual);
    }

    public void near(String label, double expected, double actual, double tolerance) {
        total++;
        if (Math.abs(expected - actual) <= tolerance) return;
        fail(label + " — 기대 " + expected + " 실제 " + actual + " (허용 " + tolerance + ")");
    }

    public void truth(String label, boolean condition) {
        total++;
        if (condition) return;
        fail(label);
    }

    /** 실패를 직접 기록한다. 반복 검사에서 첫 몇 건만 남기고 싶을 때 쓴다. */
    public void fail(String message) {
        failures.add(message);
    }

    /** 검사 횟수만 올린다. 반복 검사에서 통과 건수를 세기 위한 것. */
    public void counted() {
        total++;
    }

    public int getTotal() {
        return total;
    }

    public List<String> getFailures() {
        return failures;
    }
}
