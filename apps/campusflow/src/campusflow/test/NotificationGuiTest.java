package campusflow.test;

import campusflow.gui.CampusFlowFrame;
import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.CampusLayout;
import campusflow.model.Floor;
import campusflow.model.PlaceKind;
import campusflow.notification.CongestionMonitor;
import campusflow.notification.NotificationRule;
import campusflow.notification.NotificationSettingsStore;
import campusflow.simulation.SimulationEngine;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collections;
import javax.imageio.ImageIO;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/** 트레이와 OS 팝업 없이 실제 등록창 구성·프레임 해제를 검증한다. */
public final class NotificationGuiTest implements TestSuite {
    public String getName() { return "예측 알림 GUI 연결·독립성·종료"; }
    public void run(final Assertions check) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            System.out.println("         알림 JFrame 검사 생략: 헤드리스 환경");
            return;
        }
        final Path directory = Files.createTempDirectory("campusflow-notification-gui-");
        String original = System.getProperty("campusflow.notifications.dir");
        System.setProperty("campusflow.notifications.dir", directory.toString());
        try {
            SwingUtilities.invokeAndWait(new Runnable() {
                public void run() {
                    CampusFlowFrame frame = null;
                    JDialog dialog = null;
                    try {
                        Campus campus = new Campus();
                        Building building = new Building("B", "테스트관", PlaceKind.LECTURE, 0, 0);
                        campus.addBuilding(building);
                        campus.addFloor(new Floor("F", building, "1", 100, 1));
                        campus.addFloor(new Floor("Z", building, "2", 0, 0));
                        SimulationEngine engine = new SimulationEngine(campus, Collections.emptyList());
                        frame = new CampusFlowFrame(engine, new CampusLayout(),
                                Clock.fixed(Instant.parse("2026-12-07T01:00:00Z"), ZoneOffset.UTC));
                        double cursor = ((Double) field(frame, "currentSeconds")).doubleValue();
                        Method get = CampusFlowFrame.class.getDeclaredMethod("notificationController"); get.setAccessible(true);
                        Object controller = get.invoke(frame);
                        Method start = controller.getClass().getDeclaredMethod("start"); start.setAccessible(true); start.invoke(controller);
                        CongestionMonitor monitor = (CongestionMonitor) field(controller, "monitor");
                        check.truth("알림 모듈 독립 생성", monitor != null);
                        monitor.put(new NotificationRule("B", "F", true, false));
                        Runnable restore = (Runnable) field(field(controller, "tray"), "open");
                        restore.run();
                        check.truth("트레이 열기는 메인 창을 복원", frame.isVisible());
                        check.truth("트레이 복원은 알림창을 새로 만들지 않음", field(controller, "dialog") == null);
                        check.truth("트레이 복원은 재생을 자동 시작하지 않음", !((Timer) field(frame, "timer")).isRunning());
                        Method show = controller.getClass().getDeclaredMethod("show", Building.class);
                        show.setAccessible(true);
                        show.invoke(controller, building);
                        dialog = (JDialog) field(controller, "dialog");
                        check.truth("명시적 예측 알림 요청은 관리창을 표시", dialog.isVisible());
                        check.truth("등록창은 비모달", !dialog.isModal());
                        check.same("알림창 기본 버튼은 확인", "확인", dialog.getRootPane().getDefaultButton().getText());
                        dialog.getRootPane().getDefaultButton().doClick();
                        check.truth("확인은 앱/감시를 종료하지 않음", frame.isDisplayable() && !monitor.isClosed());
                        frame.setVisible(false);
                        restore.run();
                        restore.run();
                        check.truth("반복 트레이 복원 후 메인 창 표시", frame.isVisible());
                        check.truth("확인으로 닫은 알림창을 다시 열지 않음", !dialog.isVisible());
                        check.truth("반복 복원은 기존 알림 모듈을 유지", field(controller, "monitor") == monitor);
                        check.same("트레이 복원은 등록한 알림을 유지", 1, monitor.rules().size());
                        show.invoke(controller, building);
                        check.truth("복원 후에도 명시적으로 관리창 열기 가능", dialog.isVisible());
                        dialog.setVisible(false);
                        frame.setVisible(false);
                        restore.run();
                        check.truth("숨길 때 함께 닫은 관리창도 자동 복원하지 않음", !dialog.isVisible());
                        check.truth("복원 후 감시 유지", !monitor.isClosed());
                        check.truth("복원 후 재생 정지 유지", !((Timer) field(frame, "timer")).isRunning());
                        check.same("메인 X는 자동 종료하지 않음", JFrame.DO_NOTHING_ON_CLOSE, frame.getDefaultCloseOperation());
                        final int[] closeChoice = {-1};
                        Class<?> promptType = Class.forName("campusflow.gui.NotificationController$ClosePrompt");
                        Object prompt = java.lang.reflect.Proxy.newProxyInstance(promptType.getClassLoader(), new Class<?>[] {promptType},
                                new java.lang.reflect.InvocationHandler() {
                                    public Object invoke(Object proxy, Method method, Object[] arguments) { return Integer.valueOf(closeChoice[0]); }
                                });
                        Field promptField = controller.getClass().getDeclaredField("closePrompt");
                        promptField.setAccessible(true); promptField.set(controller, prompt);
                        frame.dispatchEvent(new java.awt.event.WindowEvent(frame, java.awt.event.WindowEvent.WINDOW_CLOSING));
                        check.truth("종료 선택 취소 시 앱/감시 유지", frame.isDisplayable() && !monitor.isClosed());
                        check.truth("종료 선택 취소 시 시계 유지", ((Timer) field(frame, "clockTimer")).isRunning());
                        javax.swing.JComboBox<?> floors = (javax.swing.JComboBox<?>) field(dialog, "floors");
                        check.same("정원 0인 층은 선택 목록에서 제외", 2, floors.getItemCount());
                        check.same("건물 전체 선택 제공", "건물 전체", floors.getItemAt(0).toString());
                        check.same("등록층은 표시명 제공", "1층", floors.getItemAt(1).toString());
                        check.near("알림 초기화가 재생 시각을 바꾸지 않음", cursor, ((Double) field(frame, "currentSeconds")).doubleValue(), 0);
                        check.truth("앱 시계 타이머 유지", ((Timer) field(frame, "clockTimer")).isRunning());
                        dialog.validate();
                        java.awt.Container content = dialog.getContentPane();
                        BufferedImage image = new BufferedImage(content.getWidth(), content.getHeight(), BufferedImage.TYPE_INT_RGB);
                        Graphics2D graphics = image.createGraphics();
                        try { content.printAll(graphics); } finally { graphics.dispose(); }
                        Path output = Path.of("build", "feedback7-design", "notification-dialog.png");
                        Files.createDirectories(output.getParent());
                        ImageIO.write(image, "png", output.toFile());
                        closeChoice[0] = 1;
                        frame.dispatchEvent(new java.awt.event.WindowEvent(frame, java.awt.event.WindowEvent.WINDOW_CLOSING));
                        check.truth("앱 종료 선택 시 프레임 해제", !frame.isDisplayable());
                        check.truth("프레임 해제 시 감시 종료", monitor.isClosed());
                        check.truth("프레임 해제 시 시계 종료", !((Timer) field(frame, "clockTimer")).isRunning());
                        restore.run();
                        check.truth("종료 후 트레이 콜백은 창을 되살리지 않음", !frame.isDisplayable() && !frame.isVisible());
                        try (NotificationSettingsStore reopened = new NotificationSettingsStore(directory.resolve("notifications.properties"))) {
                            check.same("프레임 해제 시 설정 잠금 해제", 1, reopened.load().size());
                        }
                    } catch (Exception failure) { throw new RuntimeException(failure); }
                    finally { if (dialog != null) dialog.dispose(); if (frame != null) frame.dispose(); }
                }
            });
        } finally {
            if (original == null) System.clearProperty("campusflow.notifications.dir");
            else System.setProperty("campusflow.notifications.dir", original);
            Files.deleteIfExists(directory.resolve("notifications.properties"));
            Files.deleteIfExists(directory.resolve("notifications.properties.lock"));
            Files.deleteIfExists(directory);
        }
    }
    private static Object field(Object instance, String name) throws Exception {
        Field field = instance.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(instance);
    }
}
