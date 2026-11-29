package campusflow;

import campusflow.gui.CampusFlowFrame;
import campusflow.io.DataLoader;
import campusflow.io.WalkScenarioLoader;
import campusflow.io.ElevatorLoader;
import campusflow.io.ElevatorAreaLoader;
import campusflow.io.ElevatorEventLoader;
import campusflow.io.DataLoader.CampusData;
import campusflow.simulation.SimulationEngine;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.io.File;

public class Main {
    public static void main(String[] args) {
        // 데이터 경로는 현재 작업 디렉터리 기준이다. 프로젝트 루트에서 실행할 것.
        final boolean events = args.length > 0 && "--elevator-events".equals(args[0]);
        final int offset = events ? 1 : 0;
        final File dataDirectory = new File(args.length > offset ? args[offset] : DataLoader.DEFAULT_DIRECTORY);
        final File scenarioFile = new File(args.length > offset + 1 ? args[offset + 1] : WalkScenarioLoader.DEFAULT_FILE);

        // 데이터/주간 사건 생성은 EDT 밖에서 끝내고 화면 생성만 EDT에 전달한다.
        try {
            long started = System.currentTimeMillis();
            final CampusData data = new DataLoader().load(dataDirectory);
            new ElevatorLoader().load(new File(args.length > offset + 2 ? args[offset + 2]
                    : ElevatorLoader.DEFAULT_FILE), data.getCampus());
            campusflow.model.WalkScenario walk = new WalkScenarioLoader().load(scenarioFile, data.getCampus());
            final SimulationEngine engine = events ? new SimulationEngine(data.getCampus(), data.getStudents(), walk,
                    new ElevatorEventLoader().load(new File(args.length > offset + 3 ? args[offset + 3]
                            : ElevatorEventLoader.DEFAULT_FILE), data.getCampus()),
                    new ElevatorAreaLoader().load(new File(args.length > offset + 4 ? args[offset + 4]
                            : "data/elevator_area_scenario.csv"), data.getCampus()))
                    : new SimulationEngine(data.getCampus(), data.getStudents(), walk);

            System.out.println("데이터 로딩 완료 "
                    + (System.currentTimeMillis() - started) + "ms"
                    + " — 장소(실외 포함) " + data.getCampus().getBuildings().size()
                    + " / 경로 노드 " + data.getCampus().getFloors().size()
                    + " / 간선 " + data.getCampus().getLinks().size()
                    + " / 학생 " + data.getStudents().size()
                    + " / 지도 지점 " + data.getLayout().getPlaces().size());

            SwingUtilities.invokeLater(new Runnable() {
                @Override
                public void run() {
                    try { new CampusFlowFrame(engine, data.getLayout()).setVisible(true); }
                    catch (Exception exception) { showFailure(exception); }
                }
            });
        } catch (final Exception exception) {
            showFailure(exception);
        }
    }

    private static void showFailure(final Exception exception) {
        exception.printStackTrace();
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                JOptionPane.showMessageDialog(null,
                        "CampusFlow 실행 중 오류가 발생했습니다.\n" + exception.getMessage(),
                        "오류", JOptionPane.ERROR_MESSAGE);
            }
        });
    }
}
