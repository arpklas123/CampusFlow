package campusflow.test;

import campusflow.algorithm.RouteFinder;
import campusflow.io.DataLoader;
import campusflow.io.DataLoader.CampusData;
import campusflow.model.Campus;
import campusflow.model.Floor;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 여러 스레드가 같은 엔진을 동시에 두들겨도 안전한가.
 *
 * 기존 순수성 검사는 <b>같은 스레드에서 두 번</b> 부르는 형태라, 두 번째 호출은 이미
 * 채워진 캐시를 읽는다. 경쟁이 일어나는 "캐시가 비어 있는데 둘이 동시에 채우는"
 * 순간을 원리적으로 통과하지 못한다. 실제로 GUI 는 재생 타이머(EDT)와 하루 추이
 * 계산({@code SwingWorker})이 같은 엔진을 동시에 쓴다 (docs/DEFECTS.md 결함 1).
 *
 * <p><b>경쟁을 유발해서 잡지 않는다.</b> 32스레드 200라운드로 재현율이 1.5%라
 * 영구 검사로 쓸 수 없다. 대신 <b>경쟁이 성립할 수 없는 성질</b>을 단언한다 —
 * 로딩이 끝나면 캐시가 완비되어 이후 쓰기가 없어야 한다. 이건 결정적이다.
 */
public class ConcurrencyTest implements TestSuite {
    private static final int THREADS = 16;
    private static final int ROUNDS = 30;

    public String getName() {
        return "동시성 (RouteFinder 캐시)";
    }

    public void run(Assertions check) throws Exception {
        CampusData data = new DataLoader().load(new File(DataLoader.DEFAULT_DIRECTORY));
        Campus campus = data.getCampus();

        cacheIsCompleteAfterConstruction(check, campus);
        concurrentLookupsAgree(check, campus);
    }

    /**
     * 생성이 끝나면 캐시가 전 출발 층에 대해 채워져 있어야 한다.
     *
     * 지연 채움이면 조회 때마다 {@code HashMap} 에 쓰기가 일어나고, 두 스레드가
     * 겹치면 리사이즈 중 항목이 사라져 {@code resolve()} 가 {@code null} 을 돌려준다.
     * 미리 채워 두면 이후는 읽기뿐이라 경쟁 자체가 성립하지 않는다.
     *
     * 층이 72개뿐이라 워밍업 비용이 사실상 없고, "로딩이 끝나면 캠퍼스는 불변"이라는
     * 기존 설계 의도와도 맞는다.
     */
    @SuppressWarnings("unchecked")
    private void cacheIsCompleteAfterConstruction(Assertions check, Campus campus)
            throws Exception {
        RouteFinder finder = new RouteFinder(campus);
        int expected = campus.getFloors().size();

        Map<Floor, ?> previous = readCache(finder, "previousByOrigin");
        Map<Floor, ?> distances = readCache(finder, "distanceByOrigin");

        check.same("생성 직후 경로 캐시가 전 출발 층에 대해 채워져 있다",
                expected, previous.size());
        check.same("생성 직후 거리 캐시가 전 출발 층에 대해 채워져 있다",
                expected, distances.size());

        // 조회가 캐시를 더 건드리지 않아야 한다 = 이후 쓰기 없음
        List<Floor> floors = campus.getFloors();
        finder.findRoute(floors.get(0), floors.get(floors.size() - 1));
        check.same("조회 후에도 경로 캐시 크기가 그대로다",
                expected, readCache(finder, "previousByOrigin").size());
    }

    @SuppressWarnings("unchecked")
    private Map<Floor, ?> readCache(RouteFinder finder, String fieldName) throws Exception {
        Field field = RouteFinder.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        return (Map<Floor, ?>) field.get(finder);
    }

    /**
     * 여러 스레드가 동시에 조회해도 결과가 같아야 하고 예외가 나지 않아야 한다.
     *
     * 확률적이라 이것만으로는 결함을 잡지 못한다. 위의 결정적 검사를 보완하는
     * 용도이며, 고친 뒤 실제로 안전해졌는지 보는 데 쓴다.
     */
    private void concurrentLookupsAgree(Assertions check, final Campus campus)
            throws Exception {
        final List<Floor> floors = campus.getFloors();

        for (int round = 0; round < ROUNDS; round++) {
            final RouteFinder finder = new RouteFinder(campus);
            final CountDownLatch gate = new CountDownLatch(1);
            final CountDownLatch done = new CountDownLatch(THREADS);
            final AtomicReference<Throwable> thrown = new AtomicReference<Throwable>();
            final AtomicInteger empty = new AtomicInteger();

            for (int i = 0; i < THREADS; i++) {
                // 스레드마다 다른 출발 층 — 서로 다른 키로 동시에 쓰게 만든다
                final Floor origin = floors.get(i % floors.size());
                final Floor target = floors.get((i * 7 + 13) % floors.size());
                Thread worker = new Thread(new Runnable() {
                    public void run() {
                        try {
                            gate.await();
                            if (!origin.equals(target)
                                    && finder.findRoute(origin, target).isEmpty()) {
                                empty.incrementAndGet();
                            }
                        } catch (Throwable error) {
                            thrown.compareAndSet(null, error);
                        } finally {
                            done.countDown();
                        }
                    }
                });
                worker.setDaemon(true);
                worker.start();
            }

            gate.countDown();
            if (!done.await(30, TimeUnit.SECONDS)) {
                check.fail("동시 조회가 30초 안에 끝나지 않음 — HashMap 무한 루프 의심"
                        + " (라운드 " + round + ")");
                return;
            }
            if (thrown.get() != null) {
                check.fail("동시 조회 중 예외 — " + thrown.get().getClass().getName()
                        + ": " + thrown.get().getMessage() + " (라운드 " + round + ")");
                return;
            }
            if (empty.get() > 0) {
                check.fail("연결된 그래프인데 빈 경로가 " + empty.get() + "건 나왔다"
                        + " — 캐시 손상 (라운드 " + round + ")");
                return;
            }
            check.counted();
        }
    }
}
