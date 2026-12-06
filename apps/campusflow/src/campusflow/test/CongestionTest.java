package campusflow.test;

import campusflow.model.CongestionLevel;
import campusflow.simulation.CongestionAnalyzer;

/**
 * 혼잡도 임계값 경계.
 *
 * 0.50 / 0.80 은 '이상'이다 — 경계값 자체가 위 등급에 들어간다.
 * 용량 0 을 0.0 으로 돌려주는 것도 여기서 고정한다. 정원 0 인 층과 용량 미정인
 * 보도 간선이 실제로 있어서, 이 방어가 빠지면 나누기에서 터진다.
 */
public class CongestionTest implements TestSuite {
    public String getName() {
        return "혼잡도 임계값 (CongestionAnalyzer)";
    }

    public void run(Assertions check) {
        CongestionAnalyzer analyzer = new CongestionAnalyzer();

        check.truth("0.49 → LOW", analyzer.toLevel(0.49) == CongestionLevel.LOW);
        check.truth("0.50 → MEDIUM (경계 포함)", analyzer.toLevel(0.50) == CongestionLevel.MEDIUM);
        check.truth("0.79 → MEDIUM", analyzer.toLevel(0.79) == CongestionLevel.MEDIUM);
        check.truth("0.80 → HIGH (경계 포함)", analyzer.toLevel(0.80) == CongestionLevel.HIGH);
        check.truth("1.00 → HIGH", analyzer.toLevel(1.00) == CongestionLevel.HIGH);

        // 층 점유율은 100%를 넘을 수 있다 — 대기 인원은 복도에 있는데 분모는 좌석 수다.
        check.truth("1.50 → HIGH (상한 없음)", analyzer.toLevel(1.50) == CongestionLevel.HIGH);
        check.near("초과 비율이 잘리지 않는다", 1.5, analyzer.getRatio(150, 100), 1e-9);

        check.near("절반", 0.5, analyzer.getRatio(50, 100), 1e-9);
        check.near("0명", 0.0, analyzer.getRatio(0, 100), 1e-9);

        // 정원 0 인 층(본관 7·8·9층, 스포 3층)과 용량 미정인 보도 간선.
        check.near("용량 0 은 0.0", 0.0, analyzer.getRatio(30, 0), 1e-9);
        check.near("용량 음수도 0.0", 0.0, analyzer.getRatio(30, -1), 1e-9);
        check.truth("용량 0 은 LOW", analyzer.toLevel(analyzer.getRatio(999, 0))
                == CongestionLevel.LOW);
    }
}
