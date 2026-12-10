package campusflow.gui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JPanel;

/** 닫기 요청은 선택이 확정될 때까지 앱의 작업 상태를 바꾸지 않는다. */
final class NotificationCloseDialog extends JDialog {
    static final int HIDE = 0;
    static final int EXIT = 1;
    private int choice = -1;

    NotificationCloseDialog(JFrame owner) {
        super(owner, "CampusFlow 닫기", true);
        setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        JPanel body = new JPanel(new BorderLayout(0, 16));
        body.setBackground(DashboardCard.BACKGROUND);
        body.setBorder(BorderFactory.createEmptyBorder(20, 22, 18, 22));
        body.add(DashboardCard.label("CampusFlow를 어떻게 닫을까요?", 20, Theme.INK), BorderLayout.NORTH);
        DashboardCard explanation = new DashboardCard(new java.awt.GridLayout(0, 1, 0, 8));
        explanation.add(DashboardCard.label("트레이로 숨기기", 14, Theme.ACCENT_DEEP));
        explanation.add(DashboardCard.label("창을 숨기고 예측 알림 감시는 계속합니다.", 12, Theme.MUTED));
        explanation.add(DashboardCard.label("앱 종료", 14, Theme.INK));
        explanation.add(DashboardCard.label("앱과 알림 감시를 모두 종료합니다. 등록한 설정은 유지됩니다.", 12, Theme.MUTED));
        body.add(explanation, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        actions.add(action("취소", -1, false));
        actions.add(action("앱 종료", EXIT, false));
        JButton hide = action("트레이로 숨기기", HIDE, true);
        actions.add(hide);
        body.add(actions, BorderLayout.SOUTH);
        setContentPane(body);
        getRootPane().setDefaultButton(hide);
        getRootPane().registerKeyboardAction(new ActionListener() {
            public void actionPerformed(ActionEvent event) { dispose(); }
        }, javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
                javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
        pack();
        setResizable(false);
        setLocationRelativeTo(owner);
    }
    private JButton action(String text, final int selected, boolean primary) {
        JButton button = new NotificationDialog.ActionButton(text, primary);
        button.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent event) { choice = selected; dispose(); }
        });
        return button;
    }
    int choose() {
        try { setVisible(true); return choice; }
        finally { dispose(); }
    }
}
