package campusflow.test;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 테스트 진입점.
 *
 * 무의존성 원칙 때문에 JUnit 을 끌어올 수 없어 {@code main()} 기반 자체 러너를
 * 쓴다 (이슈 #13, 방안 b). 실패가 있으면 종료 코드 1 로 끝난다.
 *
 * <pre>
 *   run-tests.bat        Windows
 *   ./run-tests.sh       macOS / Linux
 *   java -cp out campusflow.test.TestRunner
 * </pre>
 *
 * 데이터를 읽는 묶음이 있으므로 <b>프로젝트 루트에서</b> 실행해야 한다.
 */
public class TestRunner {
    public static void main(String[] args) throws Exception {
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8.name());

        List<TestSuite> suites = new ArrayList<TestSuite>();
        suites.add(new ScheduleTest());
        suites.add(new CongestionTest());
        suites.add(new NotificationTest());
        suites.add(new NotificationGuiTest());
        suites.add(new CsvTest());
        suites.add(new RouteTest());
        suites.add(new FloorRuleTest());
        suites.add(new IntegrityTest());
        suites.add(new RegressionTest());
        suites.add(new LoaderFailureTest());
        suites.add(new InvariantTest());
        suites.add(new ConcurrencyTest());
        suites.add(new BoundaryTest());
        suites.add(new ModelSafetyTest());
        suites.add(new GuiStateTest());
        suites.add(new WalkNetworkTest());
        suites.add(new WalkQueueTest());
        suites.add(new ElevatorTest());
        suites.add(new SingleCarElevatorTest());
        suites.add(new CampusElevatorTimelineTest());
        suites.add(new ElevatorGroupTest());
        suites.add(new CampusGroupElevatorTest());
        suites.add(new ModeChoiceTest());
        suites.add(new MultiGroupElevatorTest());
        suites.add(new CampusJourneyPlannerTest());
        suites.add(new WalkElevatorTimelineTest());
        suites.add(new ElevatorAreaLimitTest());
        suites.add(new ElevatorAreaScenarioTest());
        suites.add(new ElevatorAppTimelineTest());
        suites.add(new ElevatorSecondsPlaybackTest());
        suites.add(new ElevatorLiveChoiceTest());
        suites.add(new ApplicationOptionsTest());
        suites.add(new ElevatorChatIntegrationTest());
        suites.add(new DormDisplayNameTest());
        suites.add(new SunmoonChatTest());
        suites.add(new QueryTest());
        suites.add(new SemanticChatTest());
        suites.add(new CampusViewsTest());
        suites.add(new ElevatorObservedEtaTest());
        suites.add(new RouteComparisonTest());

        int totalChecks = 0;
        int failedSuites = 0;
        List<String> allFailures = new ArrayList<String>();
        long started = System.currentTimeMillis();

        for (TestSuite suite : suites) {
            Assertions check = new Assertions();
            String error = null;
            long suiteStarted = System.currentTimeMillis();
            try {
                suite.run(check);
            } catch (Exception thrown) {
                error = thrown.getClass().getSimpleName()
                        + (thrown.getMessage() != null ? ": " + thrown.getMessage() : "");
            }
            long elapsed = System.currentTimeMillis() - suiteStarted;
            totalChecks += check.getTotal();

            List<String> failures = check.getFailures();
            boolean passed = failures.isEmpty() && error == null;
            if (!passed) failedSuites++;

            out.println(String.format("%s %-34s %5d개 검사  %4dms",
                    passed ? "[통과]" : "[실패]", suite.getName(), check.getTotal(), elapsed));

            if (error != null) {
                out.println("         예외로 중단됨 — " + error);
                allFailures.add(suite.getName() + " — 예외: " + error);
            }
            for (String failure : failures) {
                out.println("         " + failure);
                allFailures.add(suite.getName() + " — " + failure);
            }
        }

        long elapsed = System.currentTimeMillis() - started;
        out.println();
        out.println("묶음 " + (suites.size() - failedSuites) + "/" + suites.size()
                + " 통과 · 검사 " + totalChecks + "개 · " + elapsed + "ms");

        if (!allFailures.isEmpty()) {
            out.println("\n실패 " + allFailures.size() + "건:");
            for (String failure : allFailures) {
                out.println("  - " + failure);
            }
            System.exit(1);
        }
    }
}
