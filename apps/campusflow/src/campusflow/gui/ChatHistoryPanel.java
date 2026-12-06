package campusflow.gui;

import campusflow.model.CongestionLevel;
import campusflow.model.LinkType;
import campusflow.model.Schedule;
import campusflow.simulation.query.QueryEvidenceRow;
import campusflow.simulation.query.QueryFlow.ChatAnswer;
import campusflow.simulation.query.QueryFlow.SnapshotSection;
import campusflow.simulation.query.ValidatedQuery;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JEditorPane;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JTextPane;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicProgressBarUI;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.text.JTextComponent;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.Locale;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 시뮬레이션 대시보드의 질의응답 기록과 입력 영역. */
final class ChatHistoryPanel extends JPanel {
    private static final Color HISTORY = new Color(247, 249, 251);
    private static final int CONVERSATION_GUTTER = 12;
    private static final Color STATUS_INK = new Color(0, 108, 75);
    private final Transcript transcript = new Transcript();
    private final JScrollPane history = new JScrollPane(transcript);
    private final QuestionField input = new QuestionField("혼잡도나 인원을 물어보세요");
    private final JButton send = button("전송 →", true);
    private final JButton cancel = button("취소", false);
    private final JPanel suggestions = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 7));
    private final JLabel status = DashboardCard.label("질문을 해석하는 중…", 12, Theme.ACCENT_DEEP);
    private final int timelineStart;
    private final int timelineEnd;
    private Actions actions;
    private int questionCount;

    interface Actions {
        boolean ask(String question);
        void cancel();
        boolean canShowBuildingOnMap(ValidatedQuery query);
        void navigate(ValidatedQuery query, boolean map);
    }

    ChatHistoryPanel(int timelineStart, int timelineEnd) {
        super(new BorderLayout());
        this.timelineStart = timelineStart;
        this.timelineEnd = timelineEnd;
        setBackground(Theme.PANEL);
        history.setBorder(BorderFactory.createEmptyBorder());
        history.getViewport().setBackground(HISTORY);
        history.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        JScrollBar scroll = history.getVerticalScrollBar();
        scroll.setUnitIncrement(20);
        scroll.setPreferredSize(new Dimension(9, 0));
        scroll.setUI(new HistoryScrollBar());
        add(history, BorderLayout.CENTER);

        suggestions.setBackground(Theme.PANEL);
        suggestions.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.RULE_SOFT));
        addSuggestion("본관 3층 인원", "본관 3층 지금 몇 명 있어?");
        addSuggestion("가장 혼잡한 층", "공학관에서 가장 혼잡한 층은 어디야?");
        addSuggestion("두 시점 비교", "월요일 11:00과 13:00 공학관 층별 점유율 비교해줘");
        addSuggestion("현재 선택 요약", "현재 선택 결과 요약해줘");
        add(suggestions, BorderLayout.NORTH);

        JPanel composer = new JPanel(new BorderLayout(8, 8));
        composer.setBackground(Theme.PANEL);
        composer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.RULE_SOFT),
                BorderFactory.createEmptyBorder(8, 12, 10, 12)));
        JPanel draft = new JPanel(new BorderLayout(8, 0));
        draft.setOpaque(false);
        JPanel field = new Surface(Theme.SUNKEN, Theme.RULE_SOFT, 13, new BorderLayout());
        input.setOpaque(false);
        input.setBorder(BorderFactory.createEmptyBorder(9, 12, 9, 12));
        field.add(input);
        draft.add(field, BorderLayout.CENTER);
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 0));
        controls.setOpaque(false);
        controls.add(cancel);
        controls.add(send);
        draft.add(controls, BorderLayout.EAST);
        composer.add(status, BorderLayout.NORTH);
        composer.add(draft, BorderLayout.CENTER);
        add(composer, BorderLayout.SOUTH);

        ActionListener submit = new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                if (actions.ask(input.getText())) input.setText("");
            }
        };
        input.addActionListener(submit);
        send.addActionListener(submit);
        cancel.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) { actions.cancel(); }
        });
        cancel.setVisible(false);
        status.setVisible(false);
        clear();
    }

    void setActions(Actions actions) { this.actions = actions; }

    void focusInput() { input.requestFocusInWindow(); }

    int getQuestionCount() { return questionCount; }

    void setPending(boolean pending) {
        boolean restoreInputFocus = cancel.isFocusOwner();
        input.setEditable(!pending);
        send.setEnabled(!pending);
        cancel.setVisible(pending);
        status.setVisible(pending);
        for (Component suggestion : suggestions.getComponents()) suggestion.setEnabled(!pending);
        if (!pending && restoreInputFocus) focusInput();
    }

    void clear() {
        transcript.removeAll();
        questionCount = 0;
        input.setText("");
        showNotice("건물이나 층의 인원·혼잡도를 물어보세요. 위에서 추천 질문을 고를 수도 있어요.");
    }

    void addQuestion(String question, String simulationTime) {
        if (questionCount == 0) transcript.removeAll();
        questionCount++;
        JPanel row = new JPanel(new BorderLayout(0, 6));
        row.setOpaque(false);
        JPanel meta = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        meta.setOpaque(false);
        meta.add(DashboardCard.label(simulationTime + " · 질문 시 화면 기준", 11, Theme.MUTED));
        row.add(meta, BorderLayout.SOUTH);
        JPanel bubble = new Surface(Theme.ACCENT, Theme.ACCENT, 26, new BorderLayout());
        bubble.setBorder(BorderFactory.createEmptyBorder(9, 13, 9, 13));
        bubble.add(new MessageText(question, Color.WHITE, 14, 290));
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        right.add(bubble);
        row.add(right, BorderLayout.CENTER);
        append(row);
        scrollToLatest();
    }

    void showAnswer(ChatAnswer answer) {
        ValidatedQuery first = answer.getFirstQuery();
        JPanel card = answerCard(answer.getSummary(), first == null ? "" : first.getPlaceDisplayName());
        if (first != null || !answer.getComparisonValues().isBlank() || !answer.getSnapshotSections().isEmpty()) {
            JPanel result = new Surface(Theme.SUNKEN, Theme.RULE_SOFT, 16, new BorderLayout(0, 10));
            result.setBorder(BorderFactory.createEmptyBorder(9, 10, 9, 10));
            MessageText context = new MessageText(queryHeading(answer), Theme.INK, 12, 290);
            context.setFont(Theme.sans(Font.BOLD, 12));
            result.add(context, BorderLayout.NORTH);
            if (!answer.getSnapshotSections().isEmpty()) {
                result.add(snapshotMetrics(answer.getSnapshotSections()), BorderLayout.CENTER);
            } else if (!answer.getComparisonValues().isEmpty()) {
                result.add(new MessageText(answer.getComparisonValues(), Theme.INK, 12, 290), BorderLayout.CENTER);
            }
            ValidatedQuery second = answer.getSecondQuery();
            JPanel destinations = new JPanel();
            destinations.setLayout(new BoxLayout(destinations, BoxLayout.Y_AXIS));
            destinations.setOpaque(false);
            if(!answer.getDetails().isBlank()) {
                final MessageText details=new MessageText(answer.getDetails(),Theme.MUTED,12,290);
                details.setVisible(false);
                final JButton toggle=button("계산 기준 보기 ▾",false);
                toggle.addActionListener(new ActionListener(){public void actionPerformed(ActionEvent event){
                    boolean visible=!details.isVisible();details.setVisible(visible);
                    toggle.setText(visible?"계산 기준 접기 ▴":"계산 기준 보기 ▾");
                    destinations.revalidate();destinations.repaint();
                }});
                destinations.add(toggle);destinations.add(details);destinations.add(Box.createVerticalStrut(4));
            }
            addDestination(destinations, first, second != null);
            addDestination(destinations, second, true);
            if (destinations.getComponentCount() > 0) result.add(destinations, BorderLayout.SOUTH);
            card.add(result, BorderLayout.SOUTH);
        }
        scrollToAnswer(card);
    }

    void showNotice(String notice) {
        scrollToAnswer(answerCard(notice, ""));
    }

    private JPanel answerCard(String message, String place) {
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        JPanel avatar = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        avatar.setOpaque(false);
        JPanel assistantAvatar = new Surface(Theme.ACCENT_DEEP, Theme.ACCENT_DEEP, 12, new BorderLayout());
        assistantAvatar.setPreferredSize(new Dimension(30, 30));
        JLabel mark = new JLabel(new AssistantIcon());
        mark.setHorizontalAlignment(SwingConstants.CENTER);
        assistantAvatar.add(mark);
        avatar.add(assistantAvatar);
        row.add(avatar, BorderLayout.WEST);

        JPanel content = new JPanel(new BorderLayout(0, 5));
        content.setOpaque(false);
        JPanel card = new Surface(Theme.PANEL, Theme.RULE, 20, new BorderLayout(0, 13));
        card.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        card.add(new SummaryText(message, place), BorderLayout.CENTER);
        content.add(card, BorderLayout.CENTER);
        row.add(content, BorderLayout.CENTER);
        append(row);
        return card;
    }

    private static String queryHeading(ChatAnswer answer) {
        ValidatedQuery first = answer.getFirstQuery();
        if (first == null) return "시뮬레이션 조회 근거";
        ValidatedQuery second = answer.getSecondQuery();
        if (second == null) return first.getPlaceDisplayName() + "  ·  " + queryTime(first);
        return first.getPlaceDisplayName() + "\n" + queryTime(first) + " / " + queryTime(second);
    }

    private static JPanel snapshotMetrics(List<SnapshotSection> sections) {
        JPanel list = new JPanel();
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        list.setOpaque(false);
        for (SnapshotSection section : sections) {
            String label = switch (section.target()) {
                case FLOOR -> "층";
                case STAIR -> "계단";
                case WALK -> "보행로";
            };
            if (sections.size() > 1 || section.rows().isEmpty()) {
                list.add(DashboardCard.label(label, 12, Theme.MUTED));
            }
            if (section.rows().isEmpty()) {
                list.add(new MessageText("표시할 집계가 없습니다.", Theme.MUTED, 12, 190));
            }
            for (QueryEvidenceRow row : section.rows()) {
                list.add(evidenceMetrics(row));
                list.add(Box.createVerticalStrut(4));
            }
        }
        return list;
    }

    private static JPanel evidenceMetrics(QueryEvidenceRow row) {
        JPanel metrics = new Surface(Theme.PANEL, Theme.RULE_SOFT, 12, new BorderLayout(0, 6));
        metrics.setBorder(BorderFactory.createEmptyBorder(9, 10, 9, 10));
        if (row.isWalk()) {
            metrics.add(new MessageText(row.getDisplayName(), Theme.INK, 12, 190), BorderLayout.NORTH);
            String walk = String.format(Locale.KOREA, "이동 %,d명 · 진입 대기 %,d명\n시작점 %,d명 · 끝점 %,d명",
                    row.getCount(), row.getQueuedTotal(), row.getQueuedFrom(), row.getQueuedTo());
            metrics.add(new MessageText(walk, Theme.INK, 12, 250), BorderLayout.CENTER);
            return metrics;
        }
        String count = String.format(Locale.KOREA, "%,d명", row.getCount());
        if (row.isRatioAvailable()) {
            count += String.format(Locale.KOREA, " / %,d명", row.getCapacity());
        }
        JPanel values = new JPanel(new BorderLayout());
        values.setOpaque(false);
        values.add(new MessageText(row.getDisplayName() + " · " + count, Theme.INK, 12, 190), BorderLayout.CENTER);
        metrics.add(values, BorderLayout.NORTH);
        String ratio = row.isRatioAvailable() ? String.format(Locale.ROOT, "%.1f%%", row.getRatio() * 100.0)
                : "미정";
        Color color = row.isRatioAvailable() ? Theme.of(row.getLevel()) : Theme.MUTED;
        String label = row.getLevel() == null ? "점유율" : row.getLevel().getDescription();
        values.add(pill(label + " " + ratio, row.isRatioAvailable() && row.getLevel() == CongestionLevel.HIGH
                ? Theme.HIGH_WASH : Theme.RULE_SOFT, row.getLevel() == CongestionLevel.LOW ? STATUS_INK : Theme.INK),
                BorderLayout.EAST);
        if (row.isRatioAvailable()) {
            JProgressBar fill = new JProgressBar(0, 100);
            fill.setUI(new BasicProgressBarUI());
            fill.setBorderPainted(false);
            fill.setBackground(Theme.RULE_SOFT);
            fill.setForeground(color);
            fill.setValue((int) Math.round(row.getRatio() * 100));
            fill.setPreferredSize(new Dimension(0, 6));
            fill.getAccessibleContext().setAccessibleName("점유율 " + ratio);
            metrics.add(fill, BorderLayout.SOUTH);
        }
        return metrics;
    }

    private static String queryTime(ValidatedQuery query) {
        return query.getDay() + "요일 " + Schedule.formatTime(query.getTimeMinutes());
    }

    private void addDestination(JPanel destinations, final ValidatedQuery query, boolean comparison) {
        if (query == null || query.getBuilding() == null) return;
        if (!CampusFlowFrame.DISPLAY_DAYS.contains(query.getDay())) return;
        if (query.getTimeMinutes() < timelineStart || query.getTimeMinutes() > timelineEnd) return;
        boolean walk = query.getSelectedLink() != null && query.getSelectedLink().getType() == LinkType.WALK;
        String place = query.getPlaceDisplayName();
        if (walk || comparison) {
            addNavigationButton(destinations, query, queryTime(query) + " · " + place + " 보기 →", walk);
        } else {
            if (actions.canShowBuildingOnMap(query)) {
                addNavigationButton(destinations, query, "지도에서 " + place + " 위치 보기", true);
            }
            addNavigationButton(destinations, query, place + " 층별 상세 보기", false);
        }
    }

    private void addNavigationButton(JPanel destinations, final ValidatedQuery query, String label, final boolean map) {
        JButton show = button(label, false);
        show.setToolTipText(queryTime(query) + " 시뮬레이션 화면으로 이동");
        show.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) { actions.navigate(query, map); }
        });
        if (destinations.getComponentCount() > 0) destinations.add(Box.createVerticalStrut(4));
        show.setAlignmentX(Component.LEFT_ALIGNMENT);
        show.setMaximumSize(new Dimension(Integer.MAX_VALUE, show.getPreferredSize().height));
        destinations.add(show);
    }

    private void addSuggestion(String label, final String question) {
        JButton suggestion = new ChatButton(label, false, true);
        suggestion.setFont(Theme.sans(Font.PLAIN, 12));
        suggestion.setForeground(Theme.INK);
        suggestion.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        suggestion.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                input.setText(question);
                focusInput();
            }
        });
        suggestions.add(suggestion);
    }

    private void append(JPanel row) {
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        transcript.add(row);
        transcript.add(Box.createVerticalStrut(14));
        transcript.revalidate();
        transcript.repaint();
    }

    private void scrollToLatest() {
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() { history.getVerticalScrollBar().setValue(history.getVerticalScrollBar().getMaximum()); }
        });
    }

    private void scrollToAnswer(final JPanel card) {
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                if (!SwingUtilities.isDescendingFrom(card, transcript)) return;
                Rectangle area = SwingUtilities.convertRectangle(card, new Rectangle(0, 0, card.getWidth(),
                        Math.min(card.getHeight(), history.getViewport().getExtentSize().height)), transcript);
                transcript.scrollRectToVisible(area);
            }
        });
    }

    private static JButton button(String text, boolean primary) {
        JButton button = new ChatButton(text, primary, false);
        button.setFont(Theme.sans(Font.BOLD, 12));
        button.setForeground(primary ? Color.WHITE : Theme.ACCENT_DEEP);
        button.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        return button;
    }

    static final class ChatIcon implements Icon {
        private final Component owner;
        private final int size;

        ChatIcon(Component owner, int size) {
            this.owner = owner;
            this.size = size;
        }

        @Override
        public int getIconWidth() { return size; }

        @Override
        public int getIconHeight() { return size; }

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D copy = (Graphics2D) graphics.create();
            copy.translate(x, y);
            copy.scale(size / 16.0, size / 16.0);
            copy.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            copy.setColor(owner.getForeground());
            copy.drawRoundRect(1, 2, 13, 9, 5, 5);
            copy.drawLine(4, 11, 3, 14);
            copy.drawLine(3, 14, 7, 11);
            copy.fillOval(4, 6, 2, 2);
            copy.fillOval(7, 6, 2, 2);
            copy.fillOval(10, 6, 2, 2);
            copy.dispose();
        }
    }

    static final class AssistantIcon implements Icon {
        @Override
        public int getIconWidth() { return 18; }

        @Override
        public int getIconHeight() { return 20; }

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D stroke = (Graphics2D) graphics.create();
            stroke.translate(x, y);
            stroke.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            stroke.setColor(Color.WHITE);
            stroke.setStroke(new java.awt.BasicStroke(1.6f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
            stroke.drawPolygon(new Polygon(new int[] {10, 2, 8, 6, 16, 10}, new int[] {1, 11, 11, 19, 8, 8}, 6));
            stroke.dispose();
        }
    }

    private static JPanel pill(String text, Color fill, Color color) {
        JPanel pill = new Surface(fill, fill, 15, new BorderLayout());
        pill.setBorder(BorderFactory.createEmptyBorder(3, 7, 3, 7));
        pill.add(DashboardCard.label(text, 11, color));
        return pill;
    }

    /** 입력값과 분리된 안내문으로 빈 입력과 실제 질문을 구분한다. */
    private static final class QuestionField extends JTextField {
        private final String hint;

        QuestionField(String hint) {
            this.hint = hint;
            setFont(Theme.sans(Font.PLAIN, 13));
            setForeground(Theme.INK);
            setBackground(Theme.SUNKEN);
            setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.RULE),
                    BorderFactory.createEmptyBorder(6, 10, 6, 10)));
            getAccessibleContext().setAccessibleName(hint);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (!getText().isEmpty()) return;
            graphics.setColor(Theme.MUTED);
            graphics.setFont(getFont());
            int baseline = (getHeight() - graphics.getFontMetrics().getHeight()) / 2
                    + graphics.getFontMetrics().getAscent();
            graphics.drawString(hint, getInsets().left, baseline);
        }
    }

    private static final class MessageText extends JTextArea {
        private final int wrapWidth;

        MessageText(String text, Color color, int fontSize, int wrapWidth) {
            super(text);
            this.wrapWidth = wrapWidth;
            setFont(Theme.sans(Font.PLAIN, fontSize));
            setForeground(color);
            setLineWrap(true);
            setWrapStyleWord(true);
            setOpaque(false);
            setEditable(false);
            setBorder(BorderFactory.createEmptyBorder());
        }

        @Override
        public Dimension getPreferredSize() {
            return wrappedSize(this, wrapWidth);
        }
    }

    private static final class SummaryText extends JTextPane {
        private static final Pattern METRIC = Pattern.compile("[0-9][0-9,.]*\\s*(?:명|%p?)");

        SummaryText(String message, String place) {
            setEditable(false);
            setOpaque(false);
            setForeground(Theme.INK);
            setFont(Theme.sans(Font.PLAIN, 14));
            setBorder(BorderFactory.createEmptyBorder());
            putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
            setText(message);

            SimpleAttributeSet emphasis = new SimpleAttributeSet();
            StyleConstants.setBold(emphasis, true);
            Matcher numbers = METRIC.matcher(message);
            while (numbers.find()) {
                getStyledDocument().setCharacterAttributes(numbers.start(), numbers.end() - numbers.start(), emphasis, false);
            }
            int placeStart = place.isEmpty() ? -1 : message.indexOf(place);
            if (placeStart >= 0) {
                SimpleAttributeSet location = new SimpleAttributeSet(emphasis);
                StyleConstants.setForeground(location, Theme.ACCENT_DEEP);
                getStyledDocument().setCharacterAttributes(placeStart, place.length(), location, false);
            }
        }

        @Override
        public Dimension getPreferredSize() { return wrappedSize(this, 308); }
    }

    private static Dimension wrappedSize(JTextComponent text, int preferredWidth) {
        int width = text.getWidth();
        if (width <= 0) width = Math.min(preferredWidth, text.getFontMetrics(text.getFont()).stringWidth(text.getText()) + 4);
        javax.swing.text.View view = text.getUI().getRootView(text);
        view.setSize(Math.max(1, width), Integer.MAX_VALUE);
        return new Dimension(width, (int) Math.ceil(view.getPreferredSpan(javax.swing.text.View.Y_AXIS)) + 2);
    }

    private static final class ChatButton extends JButton {
        private final boolean primary;
        private final boolean outlined;

        ChatButton(String text, boolean primary, boolean outlined) {
            super(text);
            this.primary = primary;
            this.outlined = outlined;
            setUI(new BasicButtonUI());
            setContentAreaFilled(false);
            setRolloverEnabled(true);
            setFocusPainted(false);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D copy = (Graphics2D) graphics.create();
            copy.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color background = primary ? Theme.ACCENT_DEEP : outlined ? Theme.PANEL : Theme.ACCENT_WASH;
            if (!isEnabled()) background = Theme.RULE_SOFT;
            else if (getModel().isPressed() || getModel().isRollover()) {
                background = primary ? Theme.ACCENT : Theme.RULE;
            }
            copy.setColor(background);
            int radius = outlined ? getHeight() : 13;
            copy.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            if (outlined) {
                copy.setColor(Theme.RULE);
                copy.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            }
            if (hasFocus()) {
                copy.setColor(primary ? Color.WHITE : Theme.ACCENT_DEEP);
                copy.drawRoundRect(2, 2, getWidth() - 5, getHeight() - 5, 10, 10);
            }
            copy.dispose();
            super.paintComponent(graphics);
        }
    }

    private static final class Surface extends JPanel {
        private final Color fill;
        private final Color outline;
        private final int radius;

        Surface(Color fill, Color outline, int radius, BorderLayout layout) {
            super(layout);
            this.fill = fill;
            this.outline = outline;
            this.radius = radius;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D copy = (Graphics2D) graphics.create();
            copy.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            copy.setColor(fill);
            copy.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            copy.setColor(outline);
            copy.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            copy.dispose();
        }
    }

    private static final class HistoryScrollBar extends BasicScrollBarUI {
        @Override
        protected JButton createDecreaseButton(int orientation) { return hiddenArrow(); }

        @Override
        protected JButton createIncreaseButton(int orientation) { return hiddenArrow(); }

        private JButton hiddenArrow() {
            JButton button = new JButton();
            button.setPreferredSize(new Dimension(0, 0));
            button.setFocusable(false);
            return button;
        }

        @Override
        protected void paintTrack(Graphics graphics, javax.swing.JComponent component, Rectangle bounds) {
            graphics.setColor(HISTORY);
            graphics.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
        }

        @Override
        protected void paintThumb(Graphics graphics, javax.swing.JComponent component, Rectangle bounds) {
            if (bounds.isEmpty() || !scrollbar.isEnabled()) return;
            Graphics2D copy = (Graphics2D) graphics.create();
            copy.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            copy.setColor(isThumbRollover() ? Theme.FAINT : Theme.RULE);
            copy.fillRoundRect(bounds.x + 1, bounds.y + 2, bounds.width - 3, Math.max(1, bounds.height - 4), 7, 7);
            copy.dispose();
        }
    }

    private static final class Transcript extends JPanel implements Scrollable {
        Transcript() {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBackground(HISTORY);
            setBorder(BorderFactory.createEmptyBorder(13, CONVERSATION_GUTTER, 5, CONVERSATION_GUTTER));
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 20; }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(20, visible.height - 20);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() { return true; }

        @Override
        public boolean getScrollableTracksViewportHeight() { return false; }
    }
}
