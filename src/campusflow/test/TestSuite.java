package campusflow.test;

/**
 * 테스트 묶음 하나.
 *
 * 무의존성 원칙 때문에 JUnit 을 쓸 수 없어 최소한의 자체 규약을 둔다 (이슈 #13).
 * 람다를 쓰지 않는 코드 스타일에 맞춰 인터페이스 + 구현 클래스로 만든다.
 */
public interface TestSuite {
    /** 결과에 찍히는 이름. */
    String getName();

    /** 검사를 수행한다. 실패는 예외가 아니라 {@code check} 에 쌓는다. */
    void run(Assertions check) throws Exception;
}
