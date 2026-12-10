package campusflow.gui;

import campusflow.model.Building;
import campusflow.model.Campus;
import campusflow.model.Floor;
import campusflow.notification.CongestionMonitor;
import campusflow.notification.NotificationRule;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Component;
import java.awt.Cursor;
import javax.swing.DefaultListCellRenderer;
import javax.swing.ListCellRenderer;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicArrowButton;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.IOException;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.Timer;
import javax.swing.ListSelectionModel;

/** 건물/층 선택과 알림 수명 주기를 한 창에서 관리한다. */
final class NotificationDialog extends JDialog {
    private final Campus campus;
    private final CongestionMonitor monitor;
    private final NotificationController controller;
    private final JComboBox<Building> buildings = new JComboBox<Building>();
    private final JComboBox<FloorChoice> floors = new JComboBox<FloorChoice>();
    private final DefaultListModel<String> rows = new DefaultListModel<String>();
    private final JList<String> list = new JList<String>(rows);
    private List<NotificationRule> displayed;
    private final JLabel status = new JLabel(" ");
    private final JTextArea recent = new JTextArea(5, 48);
    private final Timer refreshTimer;

    NotificationDialog(JFrame owner, Campus campus, CongestionMonitor monitor, NotificationController controller) {
        super(owner, "예측 혼잡 완화 알림", false);
        this.campus = campus;
        this.monitor = monitor;
        this.controller = controller;
        setDefaultCloseOperation(JDialog.HIDE_ON_CLOSE);
        JPanel body = new JPanel(new BorderLayout(0, 14));
        body.setBackground(DashboardCard.BACKGROUND);
        body.setBorder(BorderFactory.createEmptyBorder(20, 22, 20, 22));
        JTextArea description = new JTextArea("혼잡한 공간이 보통 이하로 바뀌면 한 번 알려드려요.\n"
                + "화면 재생과 별개로, 현재 시각의 시간표 기반 예측을 확인합니다.");
        description.setEditable(false);
        description.setOpaque(false);
        description.setFont(Theme.sans(Font.PLAIN, 12f));
        description.setForeground(Theme.MUTED);
        JPanel header = new JPanel(new BorderLayout(0, 7));
        header.setOpaque(false);
        header.add(DashboardCard.label("예측 혼잡 알림", 22, Theme.INK), BorderLayout.NORTH);
        header.add(description, BorderLayout.CENTER);
        DashboardCard registration = new DashboardCard(new BorderLayout(0, 10));
        registration.add(DashboardCard.label("알림 받을 공간", 14, Theme.INK), BorderLayout.NORTH);
        JPanel top = new JPanel(new BorderLayout(0, 14));
        top.setOpaque(false);
        top.add(header, BorderLayout.NORTH);
        top.add(registration, BorderLayout.CENTER);
        JPanel add = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        add.setOpaque(false);
        for (Building building : campus.getBuildings()) if (building.isLecture() && building.getCapacity() > 0) buildings.addItem(building);
        buildings.addActionListener(new ActionListener() { public void actionPerformed(ActionEvent event) { fillFloors(); } });
        fillFloors();
        styleCombo(buildings);
        styleCombo(floors);
        add.add(buildings);
        add.add(floors);
        JButton register = button("등록 / 다시 감시", new ActionListener() {
            public void actionPerformed(ActionEvent event) { register(); }
        });
        add.add(register);
        registration.add(add, BorderLayout.CENTER);
        status.setFont(Theme.sans(Font.PLAIN, 11f));
        status.setForeground(Theme.MUTED);
        registration.add(status, BorderLayout.SOUTH);
        body.add(top, BorderLayout.NORTH);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setBackground(Theme.PANEL);
        list.setFixedCellHeight(58);
        list.setCellRenderer(new RuleRenderer());
        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Theme.PANEL);
        scroll.setPreferredSize(new Dimension(690, 174));
        DashboardCard middle = new DashboardCard(new BorderLayout(0, 12));
        JPanel listHeader = new JPanel(new BorderLayout());
        listHeader.setOpaque(false);
        listHeader.add(DashboardCard.label("등록한 알림", 14, Theme.INK), BorderLayout.WEST);
        listHeader.add(DashboardCard.label("혼잡 ≥80%  →  보통 이하 <80%", 11, Theme.MUTED), BorderLayout.EAST);
        middle.add(listHeader, BorderLayout.NORTH);
        middle.add(scroll, BorderLayout.CENTER);
        JPanel manage = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        manage.setOpaque(false);
        manage.add(button("켜기 / 끄기", new ActionListener() { public void actionPerformed(ActionEvent event) { toggle(); } }));
        manage.add(button("선택 삭제", new ActionListener() { public void actionPerformed(ActionEvent event) { remove(); } }));
        manage.add(button("선택 다시 감시", new ActionListener() {
            public void actionPerformed(ActionEvent event) {
                NotificationRule rule = selected();
                if (rule == null) return;
                try { monitor.put(rule.withState(true, false)); refresh(); }
                catch (IOException failure) { failure(failure); }
            }
        }));
        manage.add(DashboardCard.label("완료 후 다시 감시할 수 있어요", 11, Theme.MUTED));
        middle.add(manage, BorderLayout.SOUTH);
        body.add(middle, BorderLayout.CENTER);
        recent.setEditable(false);
        recent.setLineWrap(true);
        recent.setWrapStyleWord(true);
        recent.setFont(Theme.sans(Font.PLAIN, 12f));
        recent.setForeground(Theme.MUTED);
        recent.setBackground(Theme.SUNKEN);
        recent.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        recent.setText("아직 도착한 알림이 없어요.\n알림은 이 창에서도 확인할 수 있습니다.");
        DashboardCard history = new DashboardCard(new BorderLayout(0, 10));
        JPanel historyHeader = new JPanel(new BorderLayout());
        historyHeader.setOpaque(false);
        historyHeader.add(DashboardCard.label("최근 알림", 14, Theme.INK), BorderLayout.WEST);
        historyHeader.add(DashboardCard.label("이번 실행 중 최대 20건", 11, Theme.MUTED), BorderLayout.EAST);
        history.add(historyHeader, BorderLayout.NORTH);
        JScrollPane historyScroll = new JScrollPane(recent);
        historyScroll.setBorder(BorderFactory.createEmptyBorder());
        history.add(historyScroll, BorderLayout.CENTER);
        JPanel bottom = new JPanel(new BorderLayout(0, 12));
        bottom.setOpaque(false);
        bottom.add(history, BorderLayout.NORTH);
        JTextArea note = new JTextArea("처음부터 보통 이하라면 다음 혼잡 이후를 기다려요. 일요일·조회 시간 밖에는 감시를 쉽니다.\n"
                + "앱 종료·PC 절전 중에는 알리지 않으며, OS 설정에 따라 팝업 표시가 제한될 수 있어요.");
        note.setEditable(false);
        note.setOpaque(false);
        note.setFont(Theme.sans(Font.PLAIN, 11f));
        note.setForeground(Theme.MUTED);
        bottom.add(note, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        JButton confirm = button("확인", new ActionListener() {
            public void actionPerformed(ActionEvent event) { setVisible(false); }
        });
        buttons.add(confirm);
        getRootPane().setDefaultButton(confirm);
        bottom.add(buttons, BorderLayout.SOUTH);
        body.add(bottom, BorderLayout.SOUTH);
        setContentPane(body);
        refreshTimer = new Timer(1000, new ActionListener() { public void actionPerformed(ActionEvent event) { refresh(); } });
        refresh();
        pack();
        setMinimumSize(getSize());
        setLocationRelativeTo(owner);
    }
    private JButton button(String text, ActionListener listener) {
        JButton button = new ActionButton(text, "등록 / 다시 감시".equals(text) || "확인".equals(text));
        button.addActionListener(listener);
        return button;
    }
    private void styleCombo(JComboBox<?> combo) {
        combo.setFont(Theme.sans(Font.PLAIN, 12f));
        combo.setForeground(Theme.INK);
        combo.setBackground(Theme.PANEL);
        combo.setBorder(BorderFactory.createLineBorder(Theme.RULE));
        combo.setPreferredSize(new Dimension(165, 34));
        combo.setUI(new BasicComboBoxUI() {
            @Override protected JButton createArrowButton() {
                return new BasicArrowButton(BasicArrowButton.SOUTH, Theme.SUNKEN, Theme.SUNKEN, Theme.MUTED, Theme.SUNKEN);
            }
        });
        combo.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> values, Object value, int index, boolean selected, boolean focus) {
                super.getListCellRendererComponent(values, value, index, selected, focus);
                setFont(Theme.sans(Font.PLAIN, 12f));
                setBorder(BorderFactory.createEmptyBorder(6, 9, 6, 9));
                setForeground(Theme.INK);
                setBackground(selected ? Theme.ACCENT_WASH : Theme.PANEL);
                return this;
            }
        });
    }
    static final class ActionButton extends JButton {
        private final boolean primary;
        ActionButton(String text, boolean primary) {
            super(text);
            this.primary = primary;
            setFocusPainted(false);
            setBorderPainted(false);
            setContentAreaFilled(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(Theme.sans(Font.BOLD, 12f));
            setForeground(primary ? Color.WHITE : Theme.INK);
            setBorder(BorderFactory.createEmptyBorder(8, 13, 8, 13));
        }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(primary ? (getModel().isRollover() ? Theme.ACCENT_DEEP : Theme.ACCENT)
                        : (getModel().isRollover() ? Theme.ACCENT_WASH : Theme.SUNKEN));
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                if (!primary || hasFocus()) {
                    g.setColor(hasFocus() ? Theme.ACCENT_DEEP : Theme.RULE);
                    g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
                }
            } finally { g.dispose(); }
            super.paintComponent(graphics);
        }
    }
    private static final class RuleRenderer implements ListCellRenderer<String> {
        @Override public Component getListCellRendererComponent(JList<? extends String> values, String text,
                int index, boolean selected, boolean focus) {
            String[] parts = text.split("  ·  ", 2);
            JPanel row = new JPanel(new BorderLayout(8, 3));
            row.setBackground(selected ? Theme.ACCENT_WASH : Theme.PANEL);
            row.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.RULE_SOFT),
                    BorderFactory.createEmptyBorder(8, 12, 8, 12)));
            JLabel title = DashboardCard.label(parts[0], 13, Theme.INK);
            title.setFont(Theme.sans(Font.BOLD, 13f));
            row.add(title, BorderLayout.NORTH);
            String state = parts.length > 1 ? parts[1] : "";
            Color color = state.startsWith("혼잡") ? Theme.HIGH : state.startsWith("알림 완료") ? Theme.ACCENT_DEEP : Theme.MUTED;
            row.add(DashboardCard.label(state, 11, color), BorderLayout.CENTER);
            return row;
        }
    }
    private void fillFloors() {
        floors.removeAllItems();
        floors.addItem(new FloorChoice(null));
        Building building = (Building) buildings.getSelectedItem();
        if (building != null) for (Floor floor : building.getFloors()) if (floor.getCapacity() > 0) floors.addItem(new FloorChoice(floor));
    }
    void select(Building building) {
        if (building != null && building.isLecture() && building.getCapacity() > 0) buildings.setSelectedItem(building);
    }
    private void register() {
        Building building = (Building) buildings.getSelectedItem();
        FloorChoice choice = (FloorChoice) floors.getSelectedItem();
        if (building == null || choice == null) return;
        try {
            monitor.put(new NotificationRule(building.getId(), choice.floor == null ? "" : choice.floor.getId(), true, false));
            refresh();
        } catch (IOException failure) { failure(failure); }
    }
    private NotificationRule selected() {
        int index = list.getSelectedIndex();
        return index < 0 || displayed == null || index >= displayed.size() ? null : displayed.get(index);
    }
    private void toggle() {
        NotificationRule rule = selected();
        if (rule == null) return;
        try {
            monitor.put(rule.withState(!rule.isEnabled(), rule.isCompleted()));
            refresh();
        } catch (IOException failure) { failure(failure); }
    }
    private void remove() {
        NotificationRule rule = selected();
        if (rule == null) return;
        try { monitor.remove(rule); refresh(); } catch (IOException failure) { failure(failure); }
    }
    private void failure(IOException failure) {
        JOptionPane.showMessageDialog(this, failure.getMessage(), "알림 설정 저장 실패", JOptionPane.WARNING_MESSAGE);
    }
    private void refresh() {
        NotificationRule selected = selected();
        displayed = monitor.rules();
        int selectedIndex = -1;
        for (int i = 0; i < displayed.size(); i++) {
            NotificationRule rule = displayed.get(i);
            String row = rule.label(campus) + "  ·  " + monitor.state(rule);
            if (i >= rows.size()) rows.addElement(row);
            else if (!row.equals(rows.get(i))) rows.set(i, row);
            if (selected != null && selected.key().equals(rule.key())) selectedIndex = i;
        }
        while (rows.size() > displayed.size()) rows.remove(rows.size() - 1);
        list.setSelectedIndex(selectedIndex);
        status.setText(monitor.status());
        StringBuilder text = new StringBuilder();
        for (String message : controller.recent()) {
            if (text.length() > 0) text.append("\n\n");
            text.append(message);
        }
        if (text.length() > 0 && !text.toString().equals(recent.getText())) { recent.setText(text.toString()); recent.setCaretPosition(0); }
    }
    @Override
    public void setVisible(boolean visible) {
        if (refreshTimer != null) {
            if (visible) { refresh(); refreshTimer.start(); } else refreshTimer.stop();
        }
        super.setVisible(visible);
    }
    @Override
    public void dispose() {
        if (refreshTimer != null) refreshTimer.stop();
        super.dispose();
    }
    private static final class FloorChoice {
        final Floor floor;
        FloorChoice(Floor floor) { this.floor = floor; }
        @Override public String toString() { return floor == null ? "건물 전체" : floor.getDisplayLabel(); }
    }
}
