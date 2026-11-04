package campusflow;

import campusflow.gui.CampusFlowFrame;
import campusflow.io.DataLoader;
import campusflow.io.WalkScenarioLoader;
import campusflow.io.ElevatorLoader;
import campusflow.io.DataLoader.CampusData;
import campusflow.simulation.SimulationEngine;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.io.File;

public class Main {
    public static void main(String[] args) {
        // 데이터 경로는 현재 작업 디렉터리 기준이다. 프로젝트 루트에서 실행할 것.
        final File dataDirectory = new File(
                args.length > 0 ? args[0] : DataLoader.DEFAULT_DIRECTORY);
        final File scenarioFile = new File(args.length > 1 ? args[1] : WalkScenarioLoader.DEFAULT_FILE);

        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                try {
                    long started = System.currentTimeMillis();
                    CampusData data = new DataLoader().load(dataDirectory);
                    new ElevatorLoader().load(new File(args.length > 2 ? args[2]
                            : ElevatorLoader.DEFAULT_FILE), data.getCampus());
                    SimulationEngine engine =
                            new SimulationEngine(data.getCampus(), data.getStudents(),
                                    new WalkScenarioLoader().load(scenarioFile, data.getCampus()));

                    System.out.println("데이터 로딩 완료 "
                            + (System.currentTimeMillis() - started) + "ms"
                            + " — 장소(실외 포함) " + data.getCampus().getBuildings().size()
                            + " / 경로 노드 " + data.getCampus().getFloors().size()
                            + " / 간선 " + data.getCampus().getLinks().size()
                            + " / 학생 " + data.getStudents().size()
                            + " / 지도 지점 " + data.getLayout().getPlaces().size());

                    new CampusFlowFrame(engine, data.getLayout()).setVisible(true);
                } catch (Exception exception) {
                    exception.printStackTrace();
                    JOptionPane.showMessageDialog(null,
                            "CampusFlow 실행 중 오류가 발생했습니다.\n" + exception.getMessage(),
                            "오류",
                            JOptionPane.ERROR_MESSAGE);
                }
            }
        });
    }
}
