package campusflow.gui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.font.TextAttribute;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;

/** 닫기 요청은 선택이 확정될 때까지 앱의 작업 상태를 바꾸지 않는다. */
final class NotificationCloseDialog extends JDialog {
    static final int HIDE = 0;
    static final int EXIT = 1;
    private int choice = -1;

    NotificationCloseDialog(JFrame owner) {
        super(owner, "CampusFlow 닫기", true);
        setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        JPanel body = new JPanel(new BorderLayout(0, 22));
        body.setBackground(DashboardCard.BACKGROUND);
        body.setBorder(BorderFactory.createEmptyBorder(28, 32, 24, 32));
        JPanel heading = new JPanel(new BorderLayout(0, 10));
        heading.setOpaque(false);
        JLabel logo = DashboardCard.logo(264);
        logo.setHorizontalAlignment(JLabel.CENTER);
        heading.add(logo, BorderLayout.NORTH);
        JLabel title = DashboardCard.label("창을 숨기거나 앱을 종료할 수 있어요", 25, Theme.INK);
        title.setHorizontalAlignment(JLabel.CENTER);
        title.setFont(Theme.sans(Font.PLAIN, 25f).deriveFont(
                Map.of(TextAttribute.WEIGHT, TextAttribute.WEIGHT_SEMIBOLD)));
        heading.add(title, BorderLayout.SOUTH);
        body.add(heading, BorderLayout.NORTH);

        JPanel explanation = new JPanel(new GridLayout(0, 1, 0, 10));
        explanation.setOpaque(false);
        explanation.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 1, 0, Theme.RULE),
                BorderFactory.createEmptyBorder(18, 0, 18, 0)));
        explanation.add(DashboardCard.label("창을 숨기면 예측 알림을 계속 받을 수 있어요.", 18, Theme.INK));
        explanation.add(DashboardCard.label("앱을 종료하면 알림도 멈춰요. 설정은 저장돼요.", 18, Theme.MUTED));
        body.add(explanation, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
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
        setMinimumSize(new Dimension(540, 430));
        pack();
        setResizable(false);
        setLocationRelativeTo(owner);
    }
    private JButton action(String text, final int selected, boolean primary) {
        JButton button = new NotificationDialog.ActionButton(text, primary);
        button.setFont(Theme.sans(Font.PLAIN, 17f).deriveFont(
                Map.of(TextAttribute.WEIGHT, TextAttribute.WEIGHT_MEDIUM)));
        button.setBorder(BorderFactory.createEmptyBorder(11, 16, 11, 16));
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
