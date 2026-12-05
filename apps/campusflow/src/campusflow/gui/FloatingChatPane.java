package campusflow.gui;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Point;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;

/** 건물·층 화면 위에 챗봇을 배치하며 하단 시간 조작 영역은 덮지 않는다. */
final class FloatingChatPane extends JLayeredPane {
    private static final int PANEL_WIDTH = 440;
    private static final int PANEL_HEIGHT = 640;
    private static final int BUTTON_SIZE = 66;
    private static final int MARGIN = 10;
    private static final int SHADOW = 9;
    private static final int CORNER = 26;
    private static final Color HEADER_BLUE = new Color(31, 82, 217);
    private static final Color HEADER_VIOLET = new Color(66, 48, 190);
    private static final Color HEADER_HINT = new Color(224, 232, 255);
    private static final Color READY = new Color(20, 195, 148);

    private final JComponent dashboard;
    private final ChatHistoryPanel history;
    private final JPanel popup = new Popup();
    private final JButton launcher = new Launcher();
    private final JLabel context = DashboardCard.label("", 12, HEADER_HINT);
    private final JButton reset = headerButton("", "대화 기록 초기화");
    private Point popupPosition;
    private Point dragOffset;
    private final JButton close = headerButton("×", "챗봇 닫기");

    FloatingChatPane(JComponent dashboard, ChatHistoryPanel history, Runnable resetConversation) {
        this.dashboard = dashboard;
        this.history = history;
        add(dashboard, DEFAULT_LAYER);
        popup.add(buildHeader(), BorderLayout.NORTH);
        popup.add(history, BorderLayout.CENTER);
        add(popup, PALETTE_LAYER);
        add(launcher, PALETTE_LAYER);
        popup.setVisible(false);
        reset.setIcon(new ResetIcon());

        launcher.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) { setChatOpen(true); }
        });
        close.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) { setChatOpen(false); }
        });
        reset.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                history.clear();
                resetConversation.run();
                reset.setEnabled(false);
                history.focusInput();
            }
        });
        popup.getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "closeChat");
        popup.getActionMap().put("closeChat", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) { setChatOpen(false); }
        });
    }

    void setChatOpen(boolean open) {
        if (popup.isVisible() == open) return;
        popup.setVisible(open);
        launcher.setVisible(!open);
        repaint();
        if (open) history.focusInput();
        else launcher.requestFocusInWindow();
    }

    void updateContext(String time, boolean pending) {
        if (!context.getText().equals(time)) context.setText(time);
        reset.setEnabled(!pending && history.getQuestionCount() > 0);
    }

    @Override
    public Dimension getPreferredSize() { return dashboard.getPreferredSize(); }

    @Override
    public Dimension getMinimumSize() { return dashboard.getMinimumSize(); }

    @Override
    public void doLayout() {
        int width = getWidth();
        int height = getHeight();
        dashboard.setBounds(0, 0, width, height);
        int popupWidth = Math.min(PANEL_WIDTH, Math.max(0, width - 2 * MARGIN));
        // Leave vertical space for dragging even when the dashboard is shorter than the popup.
        int verticalTravel = Math.min(120, height / 5);
        int popupHeight = Math.min(PANEL_HEIGHT, Math.max(0, height - verticalTravel));
        int x = popupPosition == null ? width - MARGIN - popupWidth : popupPosition.x;
        int y = popupPosition == null ? height - popupHeight : popupPosition.y;
        x = Math.max(0, Math.min(x, width - popupWidth));
        y = Math.max(0, Math.min(y, height - popupHeight));
        popup.setBounds(x, y, popupWidth, popupHeight);
        if (popupPosition != null) popupPosition.setLocation(x, y);
        launcher.setBounds(width - MARGIN - BUTTON_SIZE, height - BUTTON_SIZE, BUTTON_SIZE, BUTTON_SIZE);
    }

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout(10, 0)) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D copy = (Graphics2D) graphics.create();
                copy.setPaint(new GradientPaint(0, 0, HEADER_BLUE, getWidth(), 0, HEADER_VIOLET));
                copy.fillRect(0, 0, getWidth(), getHeight());
                copy.dispose();
            }
        };
        header.setOpaque(false);
        header.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 10));
        JLabel icon = new JLabel(new ChatHistoryPanel.AssistantIcon()) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D copy = (Graphics2D) graphics.create();
                copy.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                copy.setColor(new Color(255, 255, 255, 40));
                copy.fillOval(0, (getHeight() - 32) / 2, 32, 32);
                copy.dispose();
                super.paintComponent(graphics);
            }
        };
        icon.setHorizontalAlignment(SwingConstants.CENTER);
        icon.setPreferredSize(new Dimension(32, 36));
        header.add(icon, BorderLayout.WEST);
        JPanel labels = new JPanel();
        labels.setOpaque(false);
        labels.setLayout(new BoxLayout(labels, BoxLayout.Y_AXIS));
        JLabel title = DashboardCard.label("CampusFlow 도우미", 16, Color.WHITE);
        title.setFont(Theme.sans(Font.BOLD, 16));
        labels.add(title);
        labels.add(context);
        header.add(labels, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        buttons.setOpaque(false);
        buttons.add(reset);
        buttons.add(close);
        header.add(buttons, BorderLayout.EAST);
        MouseAdapter drag = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                if (SwingUtilities.isLeftMouseButton(event)) {
                    dragOffset = SwingUtilities.convertPoint(event.getComponent(), event.getPoint(), popup);
                }
            }

            @Override
            public void mouseDragged(MouseEvent event) {
                if (dragOffset == null) return;
                Point pointer = SwingUtilities.convertPoint(event.getComponent(), event.getPoint(), FloatingChatPane.this);
                popupPosition = new Point(pointer.x - dragOffset.x, pointer.y - dragOffset.y);
                doLayout();
                repaint();
            }

            @Override
            public void mouseReleased(MouseEvent event) { dragOffset = null; }
        };
        for (JComponent handle : new JComponent[] {header, icon, labels, title, context}) {
            handle.setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
            handle.setToolTipText("드래그해서 챗봇 위치 이동");
            handle.addMouseListener(drag);
            handle.addMouseMotionListener(drag);
        }
        return header;
    }

    private static JButton headerButton(String text, String label) {
        JButton button = new JButton(text);
        button.setFont(Theme.sans(Font.PLAIN, 22));
        button.setForeground(Color.WHITE);
        button.setContentAreaFilled(false);
        button.setOpaque(false);
        button.setBorder(BorderFactory.createEmptyBorder(0, 5, 2, 5));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setToolTipText(label);
        button.getAccessibleContext().setAccessibleName(label);
        return button;
    }

    private static final class ResetIcon implements Icon {
        @Override
        public int getIconWidth() { return 20; }

        @Override
        public int getIconHeight() { return 26; }

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D copy = (Graphics2D) graphics.create();
            copy.translate(x, y + 3);
            copy.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            copy.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            copy.setColor(component.isEnabled() ? Color.WHITE : new Color(190, 201, 244));
            copy.drawArc(4, 4, 12, 12, 35, 300);
            copy.drawLine(16, 4, 16, 9);
            copy.drawLine(16, 9, 11, 9);
            copy.dispose();
        }
    }

    private static final class Popup extends JPanel {
        Popup() {
            super(new BorderLayout());
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(1, 1, SHADOW, SHADOW));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D copy = (Graphics2D) graphics.create();
            copy.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int width = getWidth() - SHADOW;
            int height = getHeight() - SHADOW;
            for (int offset = SHADOW; offset > 0; offset--) {
                copy.setColor(new Color(41, 59, 102, 8));
                copy.fillRoundRect(0, offset, width + offset, height, CORNER + offset, CORNER + offset);
            }
            copy.setColor(Theme.RULE);
            copy.fillRoundRect(0, 0, width + 1, height + 1, CORNER, CORNER);
            copy.dispose();
        }

        @Override
        protected void paintChildren(Graphics graphics) {
            Graphics2D copy = (Graphics2D) graphics.create();
            copy.clip(new RoundRectangle2D.Float(1, 1, getWidth() - SHADOW - 1,
                    getHeight() - SHADOW - 1, CORNER, CORNER));
            super.paintChildren(copy);
            copy.dispose();
        }
    }

    private static final class Launcher extends JButton {
        Launcher() {
            setForeground(Color.WHITE);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText("챗봇 열기");
            getAccessibleContext().setAccessibleName("챗봇 열기");
            setIcon(new ChatHistoryPanel.ChatIcon(this, 25));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D copy = (Graphics2D) graphics.create();
            copy.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            copy.setColor(new Color(33, 68, 146, 37));
            copy.fillOval(3, 7, 60, 57);
            copy.setPaint(new GradientPaint(5, 0, getModel().isRollover() ? Theme.ACCENT_DEEP : Theme.ACCENT,
                    61, 58, HEADER_BLUE));
            copy.fillOval(5, 3, 56, 56);
            if (hasFocus()) {
                copy.setColor(Color.WHITE);
                copy.drawOval(8, 6, 49, 49);
            }
            copy.setColor(Color.WHITE);
            copy.fillOval(47, 3, 15, 15);
            copy.setColor(READY);
            copy.fillOval(50, 6, 9, 9);
            copy.dispose();
            super.paintComponent(graphics);
        }
    }
}
