package campusflow.test;

import campusflow.algorithm.RouteFinder;
import campusflow.gui.CampusMapPanel;
import campusflow.io.DataLoader;
import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.CampusLayout;
import campusflow.model.Floor;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.simulation.CongestionAnalyzer;
import campusflow.simulation.Occupancy;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.SimulationSnapshot;
import campusflow.simulation.Transit;

import javax.swing.SwingUtilities;
import java.awt.event.MouseEvent;
import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 실외 합류망과 지도-엔진 구간 대응의 회귀 검사. */
public class WalkNetworkTest implements TestSuite {
    public String getName() { return "보행로 합류 · 형상 · 지도 인원"; }

    public void run(final Assertions check) throws Exception {
        DataLoader.CampusData data = new DataLoader().load(new File(DataLoader.DEFAULT_DIRECTORY));
        final Campus campus = data.getCampus();
        final CampusLayout layout = data.getLayout();
        SimulationEngine engine = new SimulationEngine(campus, data.getStudents());
        RouteFinder finder = engine.getRouteFinder();
        Set<Link> mapped = new HashSet<Link>();
        int bent = 0;
        for (CampusLayout.Walk walk : layout.getWalks()) {
            Link link = campus.findLink(floor(campus, walk.getFrom()), floor(campus, walk.getTo()));
            check.truth("지도 구간에 실제 보도 간선이 있다", link != null && link.getType() == LinkType.WALK);
            if (link == null) continue;
            check.truth("각 간선은 지도에서 한 번만 표시된다", mapped.add(link));
            double pixels = 0;
            List<CampusLayout.Position> points = walk.getPoints();
            if (points.size() > 2) bent++;
            for (int i = 1; i < points.size(); i++) {
                pixels += Math.hypot(points.get(i).getX() - points.get(i-1).getX(),
                        points.get(i).getY() - points.get(i-1).getY());
            }
            check.truth("경로 거리도 꺾임점을 따른다: " + link.getName(),
                    Math.abs(link.getDistance() - pixels * 1.1063) <= 0.500001);
        }
        int walks = 0;
        for (Link link : campus.getLinks()) if (link.getType() == LinkType.WALK) walks++;
        check.same("모든 보도 간선이 지도에 있다", walks, mapped.size());
        check.truth("꺾임 형상을 검증했다", bent > 0);
        checkGeometry(check, layout);

        List<Building> destinations = new ArrayList<Building>();
        for (Building building : campus.getBuildings()) {
            if (!building.getKind().isWalkNode()) destinations.add(building);
            else check.same("실외 노드는 정원에 기여하지 않는다", 0, building.getCapacity());
        }
        check.same("실제 장소는 32곳 유지", 32, destinations.size());
        for (Building from : destinations) {
            for (Building to : destinations) {
                List<Floor> route = finder.findRoute(campus.getFloor(from.getName() + "-1F"),
                        campus.getFloor(to.getName() + "-1F"));
                boolean valid = !route.isEmpty();
                for (Floor node : route) {
                    Building b = node.getBuilding();
                    if (b != from && b != to && !b.getKind().isWalkNode()) valid = false;
                }
                check.truth("다른 건물을 통과하지 않는 경로: " + from.getName() + " → " + to.getName(), valid);
            }
        }

        List<Link> nRoute = finder.toLinks(finder.findRoute(campus.getFloor("N동-1F"), campus.getFloor("자연-1F")));
        List<Link> sRoute = finder.toLinks(finder.findRoute(campus.getFloor("S동-1F"), campus.getFloor("자연-1F")));
        check.truth("각 생활관의 진입로가 구별된다", nRoute.get(0) != sRoute.get(0));
        Link shared = null;
        for (Link link : nRoute) {
            if (sRoute.contains(link) && link.getFrom().getBuilding().getKind().isWalkNode()
                    && link.getTo().getBuilding().getKind().isWalkNode()) { shared = link; break; }
        }
        check.truth("생활관 경로가 공용 보행로에서 합류한다", shared != null);
        if (shared != null) {
            Occupancy occupancy = new Occupancy();
            for (List<Link> route : java.util.Arrays.asList(nRoute, sRoute)) {
                double distance = 0;
                for (Link link : route) { if (link == shared) break; distance += link.getDistance(); }
                double elapsed = (distance + shared.getDistance()/2) / (1.3 * 60);
                Floor origin = campus.getFloor(route == nRoute ? "N동-1F" : "S동-1F");
                Transit transit = new Transit(origin, route, 600 - elapsed, 1.3);
                Link at = transit.getLinkAt(600);
                check.truth("합류 후 현재 구간은 공통 간선", at == shared);
                if (at != null) occupancy.addToLink(at, 1);
            }
            check.same("공통 구간에 두 이동을 합산", 2, occupancy.getLinkCount(shared));
            check.same("앞서 지나온 진입로에 중복 계상하지 않음", 0, occupancy.getLinkCount(nRoute.get(0)));
        }

        for (int minute = 9*60; minute <= 9*60+30; minute++) {
            SimulationSnapshot snapshot = engine.snapshotAt("화", minute);
            check.same("이동 인원 보존", snapshot.getMovingCount(), snapshot.getOccupancy().getTotalOnLinks());
            check.truth("용량 미정 보도는 병목으로 판정하지 않음", onlyStairs(snapshot.getBottlenecks()));
        }
        final SimulationSnapshot snapshot = engine.snapshotAt("화", 9*60+23);
        SwingUtilities.invokeAndWait(new Runnable() { public void run() {
            CampusMapPanel panel = new CampusMapPanel(campus, layout, new CongestionAnalyzer());
            int[] bounds = layout.getBounds(46);
            panel.setSize(bounds[2], bounds[3]);
            panel.setSnapshot(snapshot);
            int checked = 0;
            for (CampusLayout.Walk walk : layout.getWalks()) {
                Link link = campus.findLink(floor(campus, walk.getFrom()), floor(campus, walk.getTo()));
                int count = snapshot.getOccupancy().getLinkCount(link);
                if (count == 0) continue;
                List<CampusLayout.Position> points = walk.getPoints();
                CampusLayout.Position a = points.get(0), b = points.get(1);
                if (Math.hypot(a.getX()-b.getX(), a.getY()-b.getY()) < 20) continue;
                int x = (a.getX() + b.getX())/2 - bounds[0];
                int y = (a.getY() + b.getY())/2 - bounds[1];
                String tip = panel.getToolTipText(new MouseEvent(panel, MouseEvent.MOUSE_MOVED,
                        0, 0, x, y, 0, false));
                check.truth("지도 조회는 실제 간선 인원을 표시", tip != null && tip.contains("현재 " + count + "명"));
                if (++checked == 3) break;
            }
            check.same("활성 구간의 지도 정보를 검사했다", 3, checked);
        } });
    }

    private static Floor floor(Campus campus, CampusLayout.Place place) {
        String name=place.isLecture() ? place.getBuildingName() : place.getName();
        return campus.getFloor(name + (name.equals("원화") ? "-2F" : "-1F"));
    }

    private boolean onlyStairs(List<Link> links) {
        for (Link link : links) if (link.getType() != LinkType.STAIR) return false;
        return true;
    }

    /** 실외 공용 구간끼리 겹쳐 그려지거나 중간에서 연결 없이 교차하지 않는가. */
    private void checkGeometry(Assertions check, CampusLayout layout) {
        List<double[]> lines = new ArrayList<double[]>();
        int owner = 0;
        for (CampusLayout.Walk walk : layout.getWalks()) {
            owner++;
            if (!walk.getFrom().getKind().isWalkNode() || !walk.getTo().getKind().isWalkNode()) continue;
            List<CampusLayout.Position> points = walk.getPoints();
            for (int i = 1; i < points.size(); i++) {
                CampusLayout.Position a = points.get(i-1), b = points.get(i);
                lines.add(new double[] {a.getX(), a.getY(), b.getX(), b.getY(), owner});
            }
        }
        int overlaps = 0, crossings = 0;
        for (int i = 0; i < lines.size(); i++) {
            double[] a = lines.get(i);
            double vx = a[2]-a[0], vy = a[3]-a[1], length = vx*vx + vy*vy;
            if (length == 0) continue;
            for (int j = i+1; j < lines.size(); j++) {
                double[] b = lines.get(j);
                if (a[4] == b[4]) continue;
                double wx = b[2]-b[0], wy = b[3]-b[1];
                double dx = b[0]-a[0], dy = b[1]-a[1], cross = vx*wy-vy*wx;
                if (Math.abs(cross) < 0.000001) {
                    if (Math.abs(vx*dy-vy*dx) > 0.000001) continue;
                    double t1 = (dx*vx + dy*vy)/length;
                    double t2 = ((b[2]-a[0])*vx + (b[3]-a[1])*vy)/length;
                    if ((Math.min(1, Math.max(t1,t2))-Math.max(0,Math.min(t1,t2))) * Math.sqrt(length) > 1) overlaps++;
                } else {
                    double t = (dx*wy-dy*wx)/cross, u = (dx*vy-dy*vx)/cross;
                    if (t > 0.001 && t < 0.999 && u > 0.001 && u < 0.999) crossings++;
                }
            }
        }
        check.same("공용 보행로가 중복 간선으로 겹치지 않음", 0, overlaps);
        check.same("공용 보행로 내부의 미연결 교차 없음", 0, crossings);
    }
}
