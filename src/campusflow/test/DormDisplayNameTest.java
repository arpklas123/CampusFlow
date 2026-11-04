package campusflow.test;

import campusflow.gui.CampusMapPanel;
import campusflow.gui.StatsPanel;
import campusflow.io.DataLoader;
import campusflow.model.CampusLayout;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.PlaceKind;
import campusflow.simulation.CongestionAnalyzer;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.SimulationSnapshot;
import campusflow.io.WalkScenarioLoader;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** 식별자와 계산을 유지하면서 생활관 표시명만 바뀌는지 확인한다. */
public class DormDisplayNameTest implements TestSuite {
    public String getName() { return "생활관 표시명 · 폴백 · 화면"; }

    public void run(final Assertions check) throws Exception {
        File directory = Files.createTempDirectory("campusflow-labels-").toFile();
        try {
            write(directory, "campus_places.csv", "name,kind,building,x,y\n"
                    + "N동,DORM,,100,100\nS동,DORM,,200,100\n정문,GATE,,300,100\n");
            write(directory, "campus_walks.csv", "from,to\nN동,S동\n");
            DataLoader loader = new DataLoader();
            check.same("파일 누락은 원래 이름", "N동", loader.loadLayout(directory).displayName("N동"));
            write(directory, "dorm_display_names.csv", "place,display_name,source\nN동,101동,사용자 확인\n");
            CampusLayout partial = loader.loadLayout(directory);
            check.same("일부 대응만 적용", "101동", partial.displayName("N동"));
            check.same("미등록 생활관 폴백", "S동", partial.displayName("S동"));
            check.same("알 수 없는 노드 폴백", "없는 노드", partial.displayName("없는 노드"));
            check.same("기존 장소 키 유지", "N동", partial.findByBuilding("N동").getName());
            check.truth("번호를 식별자로 등록하지 않음", partial.findByBuilding("101동") == null);
            check.truth("보행로 참조 동일성 유지", partial.getWalks().get(0).getFrom() == partial.findByBuilding("N동"));
            check.same("기존 생성자 호환", "N동", new CampusLayout.Place("N동", PlaceKind.DORM, "", 0, 0).getDisplayName());
            check.same("빈 표시명 폴백", "N동", new CampusLayout.Place("N동", PlaceKind.DORM, "", 0, 0, "").getDisplayName());
            String[] bad = {
                "없는곳,101동,확인", "정문,101동,확인", "N동,109동,확인", "N동,,확인",
                "N동,101동,", "N동,101동,확인\nN동,102동,확인", "N동,101동,확인\nS동,101동,확인",
                "N동,101동", "N동,101동,확인,추가"
            };
            for (int i = 0; i < bad.length; i++) {
                write(directory, "dorm_display_names.csv", "place,display_name,source\n" + bad[i] + "\n");
                invalid(check, loader, directory, i == 5 || i == 6 ? "3행" : "2행");
            }
            write(directory, "dorm_display_names.csv", "place,label,source\nN동,101동,확인\n");
            invalid(check, loader, directory, "1행");
            write(directory, "dorm_display_names.csv", "");
            invalid(check, loader, directory, "1행");
            write(directory, "dorm_display_names.csv", "\uFEFFplace,display_name,source\nN동,101동,\"지도 대조, 사용자 확인\"\n");
            check.same("BOM과 인용 쉼표 허용", "101동", loader.loadLayout(directory).displayName("N동"));
            write(directory, "dorm_display_names.csv", "place,display_name,source\n");
            check.same("헤더만 있으면 전체 폴백", "N동", loader.loadLayout(directory).displayName("N동"));
        } finally {
            File[] files = directory.listFiles();
            if (files != null) for (File file : files) Files.delete(file.toPath());
            Files.delete(directory.toPath());
        }

        final DataLoader.CampusData data = new DataLoader().load(new File(DataLoader.DEFAULT_DIRECTORY));
        String[] names = {"N동", "S동", "애국관M동", "애국관W동", "C동", "D동", "B동", "A동"};
        for (int i = 0; i < names.length; i++) {
            check.same("실제 생활관 대응 " + names[i], (101 + i) + "동", data.getLayout().displayName(names[i]));
            check.truth("원래 층 ID 유지", data.getCampus().getFloor(names[i] + "-1F") != null);
        }
        final SimulationEngine engine = new SimulationEngine(data.getCampus(), data.getStudents(),
                new WalkScenarioLoader().load(new File("data/walk_scenario.csv"), data.getCampus()));
        final SimulationSnapshot snapshot = engine.snapshotAt("화", 9*60+23);
        SwingUtilities.invokeAndWait(new Runnable() { public void run() {
            CampusMapPanel panel = new CampusMapPanel(data.getCampus(), data.getLayout(), new CongestionAnalyzer());
            int[] bounds = data.getLayout().getBounds(46);
            panel.setSize(bounds[2], bounds[3]);
            panel.setSnapshot(snapshot);
            BufferedImage image = new BufferedImage(bounds[2], bounds[3], BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = image.createGraphics();
            try { panel.paint(graphics); } finally { graphics.dispose(); }
            for (CampusLayout.Place place : data.getLayout().getPlaces()) {
                if (place.getKind() != PlaceKind.DORM) continue;
                check.same("생활관 툴팁 번호", place.getDisplayName(), panel.getToolTipText(new MouseEvent(panel,
                        MouseEvent.MOUSE_MOVED, 0, 0, place.getX()-bounds[0], place.getY()-bounds[1], 0, false)));
            }
            int tips = 0;
            for (CampusLayout.Walk walk : data.getLayout().getWalks()) {
                if (walk.getFrom().getKind() != PlaceKind.DORM && walk.getTo().getKind() != PlaceKind.DORM) continue;
                CampusLayout.Position a = walk.getPoints().get(0), b = walk.getPoints().get(1);
                String tip = panel.getToolTipText(new MouseEvent(panel, MouseEvent.MOUSE_MOVED, 0, 0,
                        (a.getX()+b.getX())/2-bounds[0], (a.getY()+b.getY())/2-bounds[1], 0, false));
                CampusLayout.Place dorm = walk.getFrom().getKind() == PlaceKind.DORM ? walk.getFrom() : walk.getTo();
                check.truth("보행로 상세에 생활관 번호", tip != null && tip.contains(dorm.getDisplayName()) && !tip.contains(dorm.getName()));
                tips++;
            }
            check.same("생활관 진입 보행로 검사", 8, tips);
            StatsPanel stats = new StatsPanel(data.getCampus(), new CongestionAnalyzer(), data.getStudents().size(), data.getLayout());
            stats.update(snapshot);
            String labels = labels(stats);
            for (String name : new String[] {"N동", "S동", "애국관M동", "애국관W동", "C동", "D동", "B동", "A동"}) {
                check.truth("통계에 기존 생활관명 노출 없음 " + name, !labels.contains(name));
            }
            for (Link link : data.getCampus().getLinks()) {
                if (link.getType() == LinkType.WALK && link.getFrom().getBuilding().getKind() == PlaceKind.DORM) {
                    check.truth("간선 표시만 변환", !data.getLayout().linkDisplayName(link).equals(link.getName()));
                }
            }
            // 실제 시점의 상위 6개에 생활관이 없더라도 통계와 대기 표시를 반드시 검사한다.
            for (Link link : data.getCampus().getLinks()) {
                if (link.getType() != LinkType.WALK || (link.getFrom().getBuilding().getKind() != PlaceKind.DORM
                        && link.getTo().getBuilding().getKind() != PlaceKind.DORM)) continue;
                campusflow.simulation.Occupancy occupancy = new campusflow.simulation.Occupancy();
                occupancy.addToLink(link, 1);
                java.util.Map<Link, campusflow.simulation.WalkMetrics> metrics =
                        new java.util.LinkedHashMap<Link, campusflow.simulation.WalkMetrics>();
                metrics.put(link, new campusflow.simulation.WalkMetrics(link, null, 1, 1, 0, 1, 1, 0, 1));
                stats.update(new SimulationSnapshot("화", 555, occupancy, java.util.Collections.<Link>emptyList(),
                        java.util.Collections.<String>emptyList(), 0, 2, 0,
                        java.util.Collections.<String, Integer>emptyMap(), metrics, "표시명 검사"));
                String title = data.getLayout().linkDisplayName(link);
                check.truth("통계 보행로 제목 번호", labels(stats).contains(title));
                check.truth("대기 구간 제목 번호", labels(stats).indexOf(title) != labels(stats).lastIndexOf(title));
            }
            String preview = System.getProperty("campusflow.preview");
            if (preview != null) {
                try { javax.imageio.ImageIO.write(image, "png", new File(preview)); }
                catch (java.io.IOException failure) { throw new IllegalStateException(failure); }
            }
        } });
    }

    private static String labels(Container parent) {
        StringBuilder text = new StringBuilder();
        for (Component child : parent.getComponents()) {
            if (child instanceof JLabel) text.append(((JLabel) child).getText()).append('\n');
            if (child instanceof Container) text.append(labels((Container) child));
        }
        return text.toString();
    }

    private static void invalid(Assertions check, DataLoader loader, File directory, String line) throws Exception {
        try {
            loader.loadLayout(directory);
            check.fail("잘못된 표시명 CSV를 거부해야 함");
        } catch (IllegalArgumentException expected) {
            check.truth("표시명 오류에 파일명·행 번호", expected.getMessage().contains("dorm_display_names.csv")
                    && expected.getMessage().contains(line));
        }
    }

    private static void write(File directory, String name, String value) throws Exception {
        Files.write(new File(directory, name).toPath(), value.getBytes(StandardCharsets.UTF_8));
    }
}
