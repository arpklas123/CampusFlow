package campusflow.test;

import campusflow.algorithm.RouteFinder;
import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.PlaceKind;

import java.util.List;

/**
 * 경로 탐색.
 *
 * 실 데이터가 아니라 손으로 만든 작은 캠퍼스를 쓴다. 최단 경로가 자명해야
 * 검사에 의미가 있기 때문이다.
 *
 * <pre>
 *   A동            B동            C동 (외딴 건물)
 *   3F                            1F
 *   |  10
 *   2F ---- 100 ---- 2F
 *   |  10             |  10
 *   1F ---- 30 ----- 1F
 * </pre>
 *
 * A-3F → B-2F 는 위층 지름길(10+100=110)보다 아래로 돌아가는 길
 * (10+10+30+10=60)이 짧다.
 */
public class RouteTest implements TestSuite {
    public String getName() {
        return "경로 탐색 (RouteFinder)";
    }

    public void run(Assertions check) {
        Campus campus = new Campus();
        Building a = new Building("BA", "A동", PlaceKind.LECTURE, 0, 0);
        Building b = new Building("BB", "B동", PlaceKind.LECTURE, 0, 0);
        Building c = new Building("BC", "C동", PlaceKind.LECTURE, 0, 0);
        campus.addBuilding(a);
        campus.addBuilding(b);
        campus.addBuilding(c);

        Floor a1 = floor(campus, "A동-1F", a, "1");
        Floor a2 = floor(campus, "A동-2F", a, "2");
        Floor a3 = floor(campus, "A동-3F", a, "3");
        Floor b1 = floor(campus, "B동-1F", b, "1");
        Floor b2 = floor(campus, "B동-2F", b, "2");
        Floor c1 = floor(campus, "C동-1F", c, "1");

        campus.addLink(new Link(LinkType.STAIR, a1, a2, 10, 40));
        campus.addLink(new Link(LinkType.STAIR, a2, a3, 10, 40));
        campus.addLink(new Link(LinkType.STAIR, b1, b2, 10, 40));
        campus.addLink(new Link(LinkType.WALK, a1, b1, 30, 0));
        campus.addLink(new Link(LinkType.WALK, a2, b2, 100, 0));

        RouteFinder finder = new RouteFinder(campus);

        // 같은 노드 — 경로는 자기 자신 하나, 간선은 없다.
        List<Floor> self = finder.findRoute(a1, a1);
        check.same("같은 노드 경로 길이", 1, self.size());
        check.same("같은 노드 간선 없음", 0, finder.toLinks(self).size());
        check.near("같은 노드 거리 0", 0.0, finder.getDistance(a1, a1), 1e-9);

        // 인접
        check.near("A-1F → B-1F 거리", 30.0, finder.getDistance(a1, b1), 1e-9);
        check.same("A-1F → B-1F 간선 수", 1, finder.toLinks(finder.findRoute(a1, b1)).size());

        // 더 짧은 우회를 고르는가 — 위층 지름길 110 대신 아래로 60.
        check.near("A-3F → B-2F 는 아래로 돌아간다", 60.0,
                finder.getDistance(a3, b2), 1e-9);
        List<Link> route = finder.toLinks(finder.findRoute(a3, b2));
        check.same("A-3F → B-2F 간선 수", 4, route.size());
        check.truth("경로에 도보가 섞인다", containsType(route, LinkType.WALK));
        check.truth("경로에 계단이 섞인다", containsType(route, LinkType.STAIR));

        // 끊긴 노드 — 빈 경로다. 예외가 아니다.
        check.truth("닿지 않는 층은 빈 경로", finder.findRoute(a1, c1).isEmpty());

        // getDistance 는 경로가 없어도 0.0 을 돌려준다. 같은 노드일 때와 값이
        // 같으므로 거리만 보고 '닿는가'를 판단하면 안 된다 — findRoute 로 볼 것.
        check.near("닿지 않는 층 거리도 0", 0.0, finder.getDistance(a1, c1), 1e-9);
        check.truth("0 거리 구분은 findRoute 로",
                finder.findRoute(a1, c1).isEmpty() && !finder.findRoute(a1, a1).isEmpty());

        // null 방어
        check.truth("null 출발지는 빈 경로", finder.findRoute(null, a1).isEmpty());
        check.near("null 거리 0", 0.0, finder.getDistance(a1, null), 1e-9);

        // 대칭 — 거리는 방향과 무관해야 한다.
        check.near("역방향 거리 동일", finder.getDistance(a3, b2),
                finder.getDistance(b2, a3), 1e-9);

        // 캐시가 결과를 바꾸지 않는가 — 출발지별 경로 캐시가 있다.
        check.near("두 번째 조회도 동일", 60.0, finder.getDistance(a3, b2), 1e-9);
    }

    private Floor floor(Campus campus, String id, Building building, String label) {
        Floor created = new Floor(id, building, label, 100, 2);
        campus.addFloor(created);
        return created;
    }

    private boolean containsType(List<Link> links, LinkType type) {
        for (Link link : links) {
            if (link.getType() == type) return true;
        }
        return false;
    }
}
