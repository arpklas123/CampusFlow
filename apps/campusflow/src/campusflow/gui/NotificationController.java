package campusflow.gui;

import campusflow.model.Building;
import campusflow.notification.CongestionMonitor;
import campusflow.notification.NotificationRule;
import campusflow.notification.NotificationSettingsStore;
import campusflow.simulation.SimulationEngine;
import java.awt.Frame;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

/** 프레임과 독립된 부가 기능. 엔진/재생 상태를 변경하지 않는다. */
final class NotificationController implements AutoCloseable {
    private final JFrame owner;
    private final SimulationEngine engine;
    private final Clock clock;
    private final Runnable pausePlayback;
    private final NotificationTray tray;
    private NotificationSettingsStore store;
    private CongestionMonitor monitor;
    private NotificationDialog dialog;
    private boolean closed;
    private String error = "";
    private final List<String> recent = new ArrayList<String>();
    interface ClosePrompt { int choose(JFrame frame); }
    private ClosePrompt closePrompt = new ClosePrompt() {
        public int choose(JFrame frame) { return new NotificationCloseDialog(frame).choose(); }
    };

    NotificationController(final JFrame owner, SimulationEngine engine, Clock clock, Runnable pausePlayback) {
        this.owner = owner;
        this.engine = engine;
        this.clock = clock;
        this.pausePlayback = pausePlayback;
        tray = new NotificationTray(new Runnable() {
            public void run() {
                if (closed) return;
                owner.setVisible(true);
                owner.setExtendedState(owner.getExtendedState() & ~Frame.ICONIFIED);
                owner.toFront();
                show(null);
            }
        }, new Runnable() {
            public void run() { owner.dispose(); }
        });
    }
    void start() {
        if (closed || monitor != null) return;
        try {
            String override = System.getProperty("campusflow.notifications.dir");
            Path directory = override == null ? Path.of(System.getProperty("user.home"), ".campusflow") : Path.of(override);
            store = new NotificationSettingsStore(directory.resolve("notifications.properties"));
            List<NotificationRule> rules = store.load();
            monitor = new CongestionMonitor(CongestionMonitor.engineSource(engine), clock, rules,
                    new CongestionMonitor.Persistence() {
                        public void save(List<NotificationRule> values) throws IOException { store.save(values); }
                    }, new CongestionMonitor.Sink() {
                        public void deliver(final String message) {
                            SwingUtilities.invokeLater(new Runnable() {
                                public void run() {
                                    if (closed) return;
                                    String delivery;
                                    try { delivery = tray.show(message) ? "OS 알림 요청 · OS 설정에 따라 표시가 제한될 수 있습니다" : "OS 알림 사용 불가 · 앱 내 기록만 표시"; }
                                    catch (RuntimeException failure) { delivery = "OS 알림 전달 실패 · 앱 내 기록만 표시"; }
                                    recent.add(0, message + "\n" + delivery);
                                    if (recent.size() > 20) recent.remove(recent.size() - 1);
                                }
                            });
                        }
                    });
            monitor.start();
            error = "";
        } catch (IOException failure) {
            error = failure.getMessage();
            closeStore();
        } catch (RuntimeException failure) {
            if (monitor != null) monitor.close();
            monitor = null;
            error = "알림을 시작하지 못했습니다: " + failure.getClass().getSimpleName();
            closeStore();
        }
    }
    void show(Building selected) {
        if (closed) return;
        start();
        if (monitor == null) {
            JOptionPane.showMessageDialog(owner, error, "예측 알림 사용 불가", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (dialog == null) dialog = new NotificationDialog(owner, engine.getCampus(), monitor, this);
        dialog.select(selected);
        dialog.setVisible(true);
        dialog.toFront();
    }
    List<String> recent() { return new ArrayList<String>(recent); }
    void requestClose() {
        if (closed) return;
        int choice = closePrompt.choose(owner);
        if (closed) return;
        if (choice == NotificationCloseDialog.HIDE) background();
        else if (choice == NotificationCloseDialog.EXIT) owner.dispose();
    }
    void background() {
        boolean installed;
        try { installed = tray.install(); }
        catch (RuntimeException failure) { installed = false; }
        if (!installed) {
            JOptionPane.showMessageDialog(owner, "트레이를 사용할 수 없어 창을 유지합니다. 앱을 켜 둔 상태에서는 감시와 앱 내 기록을 사용할 수 있습니다.",
                    "트레이로 숨기기 불가", JOptionPane.WARNING_MESSAGE);
            return;
        }
        pausePlayback.run();
        if (dialog != null) dialog.setVisible(false);
        owner.setVisible(false);
    }
    private void closeStore() {
        if (store == null) return;
        try { store.close(); } catch (IOException failure) { error = "알림 설정 잠금 해제 실패: " + failure.getMessage(); }
        store = null;
    }
    @Override
    public void close() {
        if (closed) return;
        closed = true;
        if (monitor != null) monitor.close();
        if (dialog != null) dialog.dispose();
        tray.close();
        closeStore();
    }
}
