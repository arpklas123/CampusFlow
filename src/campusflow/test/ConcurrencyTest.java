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
 * 조회가 내부 상태를 바꾸지 않으면 동시 쓰기 자체가 없다. 이건 결정적이다.
 *
 * <p><b>이건 설계 결정이다.</b> {@code synchronized} 로 지연 캐시를 감싸는 것도
 * 스레드 안전하지만, 그러면 조회가 여전히 쓰기를 일으키므로 이 검사에 걸린다.
 * {@code CLAUDE.md} 가 <i>"가변 상태는 Occupancy 하나뿐"</i> 이라고 못박고 있고
 * {@code RouteFinder} 캐시가 그 규약의 유일한 예외였다. 예외를 없애는 쪽으로 정한다 —
 * 락을 걸어 예외를 유지하는 것보다 기존 설계 의도에 맞는다. 다르게 가려면 이 검사부터
 * 바꿔야 하며, 그때는 왜 규약을 바꾸는지 커밋에 남길 것.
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

        lookupDoesNotMutate(check, campus);
        concurrentLookupsAgree(check, campus);
    }

    /**
     * <b>조회는 내부 상태를 바꾸지 않는다.</b>
     *
     * 지연 채움이면 조회 때마다 {@code HashMap} 에 쓰기가 일어나고, 두 스레드가
     * 겹치면 리사이즈 중 항목이 사라져 {@code resolve()} 가 {@code null} 을 돌려준다.
     * 조회에 쓰기가 없으면 그 경로 자체가 사라진다.
     *
     * 캐시 크기가 특정 값이어야 한다고 하지 않는다 — 미리 채워 두든, 캐시를 아예
     * 두지 않든 상관없다. <b>읽기가 쓰기를 일으키지 않는 것</b>만 본다.
     */
    private void lookupDoesNotMutate(Assertions check, Campus campus) throws Exception {
        RouteFinder finder = new RouteFinder(campus);
        List<Floor> floors = campus.getFloors();

        int previousBefore = readCache(finder, "previousByOrigin").size();
        int distanceBefore = readCache(finder, "distanceByOrigin").size();

        // 서로 다른 출발지로 여러 번 조회한다 — 지연 캐시라면 여기서 자란다
        for (int i = 0; i < Math.min(8, floors.size()); i++) {
            Floor origin = floors.get(i);
            Floor target = floors.get((i * 7 + 13) % floors.size());
            finder.findRoute(origin, target);
            finder.getDistance(origin, target);
        }

        check.same("조회가 경로 캐시를 바꾸지 않는다",
                previousBefore, readCache(finder, "previousByOrigin").size());
        check.same("조회가 거리 캐시를 바꾸지 않는다",
                distanceBefore, readCache(finder, "distanceByOrigin").size());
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
