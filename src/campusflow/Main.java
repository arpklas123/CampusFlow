package campusflow;

import campusflow.gui.CampusFlowFrame;
import campusflow.io.DataLoader;
import campusflow.io.DataLoader.CampusData;
import campusflow.simulation.SimulationEngine;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.io.File;

public class Main {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                try {
                    File dataDirectory = new File("data");
                    DataLoader loader = new DataLoader();
                    CampusData data = loader.load(dataDirectory);
                    SimulationEngine engine = new SimulationEngine(data.getCampus(), data.getStudents());
                    CampusFlowFrame frame = new CampusFlowFrame(engine);
                    frame.setVisible(true);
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
