package campusflow.gui;

import java.awt.AWTException;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.image.BufferedImage;
import javax.swing.SwingUtilities;

/** 명시적으로 사용한 알림 기능만 OS 트레이에 연결한다. */
final class NotificationTray implements AutoCloseable {
    private TrayIcon icon;
    private final Runnable open;
    private final Runnable exit;
    NotificationTray(Runnable open, Runnable exit) { this.open = open; this.exit = exit; }
    boolean install() {
        if (icon != null) return true;
        if (!SystemTray.isSupported()) return false;
        BufferedImage image = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(new Color(47, 105, 235));
            graphics.fillRoundRect(1, 1, 30, 30, 10, 10);
            graphics.setColor(Color.WHITE);
            graphics.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 24));
            graphics.drawString("C", 7, 25);
        } finally { graphics.dispose(); }
        PopupMenu menu = new PopupMenu();
        MenuItem show = new MenuItem("CampusFlow 열기");
        MenuItem quit = new MenuItem("CampusFlow 종료");
        show.addActionListener(action(open));
        quit.addActionListener(action(exit));
        menu.add(show);
        menu.addSeparator();
        menu.add(quit);
        TrayIcon candidate = new TrayIcon(image, "CampusFlow · 시간표 기반 예측 알림", menu);
        candidate.setImageAutoSize(true);
        candidate.addActionListener(action(open));
        try {
            SystemTray.getSystemTray().add(candidate);
            icon = candidate;
            return true;
        } catch (AWTException failure) { return false; }
        catch (SecurityException failure) { return false; }
    }
    private ActionListener action(final Runnable callback) {
        return new ActionListener() {
            public void actionPerformed(ActionEvent event) { SwingUtilities.invokeLater(callback); }
        };
    }
    boolean show(String message) {
        if (!install()) return false;
        icon.displayMessage("CampusFlow 예측 혼잡 완화 알림", message, TrayIcon.MessageType.INFO);
        return true;
    }
    @Override
    public void close() {
        if (icon != null) SystemTray.getSystemTray().remove(icon);
        icon = null;
    }
}
