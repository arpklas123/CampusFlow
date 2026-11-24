package campusflow.gui;

import campusflow.model.CongestionLevel;
import campusflow.model.LinkType;
import campusflow.model.Schedule;
import campusflow.simulation.query.QueryEvidenceRow;
import campusflow.simulation.query.QueryDataContext;
import campusflow.simulation.query.QueryFlow.ChatAnswer;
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
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JTextPane;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicProgressBarUI;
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
import java.awt.GridLayout;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 시뮬레이션 대시보드의 질의응답 기록과 입력 영역. */
final class ChatHistoryPanel extends JPanel {
    private static final Color HISTORY = new Color(247, 249, 251);
    private static final int CONVERSATION_WIDTH = 1060;
    private static final int CONVERSATION_GUTTER = 20;
    private static final Color STATUS_INK = new Color(0, 108, 75);
    private final Transcript transcript = new Transcript();
    private final JScrollPane history = new JScrollPane(transcript);
    private final QuestionField input = new QuestionField("추가 질문을 입력하세요 (예: 공학관에서 가장 혼잡한 층은 어디야?)");
    private final JButton send = button("전송 →", true);
    private final JButton cancel = button("취소", false);
    private final JPanel suggestions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
    private final JLabel status = DashboardCard.label("질문을 해석하는 중…", 12, Theme.ACCENT_DEEP);
    private final int timelineStart;
    private final int timelineEnd;
    private final String sourceDescription;
    private Actions actions;
    private int questionCount;

    interface Actions {
        boolean ask(String question);
        void cancel();
        boolean canShowBuildingOnMap(ValidatedQuery query);
        void navigate(ValidatedQuery query, boolean map);
    }

    ChatHistoryPanel(int timelineStart, int timelineEnd, QueryDataContext dataContext) {
        super(new BorderLayout());
        this.timelineStart = timelineStart;
        this.timelineEnd = timelineEnd;
        this.sourceDescription = dataContext.getKind() == QueryDataContext.Kind.MYSQL_SNAPSHOT
                ? "MySQL 기본 입력 · 지도·시나리오 CSV 기반 시뮬레이션 예측"
                : "로컬 CSV 기반 시뮬레이션 예측 · DB 적재본 미확인";
        setBackground(Theme.PANEL);
        setBorder(BorderFactory.createLineBorder(Theme.RULE_SOFT));
        history.setBorder(BorderFactory.createEmptyBorder());
        history.getViewport().setBackground(HISTORY);
        history.getViewport().addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                transcript.setViewportWidth(history.getViewport().getWidth());
            }
        });
        history.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        history.getVerticalScrollBar().setUnitIncrement(20);
        add(history, BorderLayout.CENTER);

        suggestions.setOpaque(false);
        suggestions.add(DashboardCard.label("추천 질문", 12, Theme.MUTED));
        addSuggestion("가장 혼잡한 층", "공학관에서 가장 혼잡한 층은 어디야?");
        addSuggestion("두 시점 비교", "월요일 11:00과 13:00 공학관 층별 점유율 비교해줘");
        addSuggestion("현재 선택 요약", "현재 선택 결과 요약해줘");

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
        JPanel aboveDraft = new JPanel(new BorderLayout());
        aboveDraft.setOpaque(false);
        aboveDraft.add(suggestions, BorderLayout.WEST);
        aboveDraft.add(status, BorderLayout.EAST);
        composer.add(aboveDraft, BorderLayout.NORTH);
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
        input.setEditable(!pending);
        send.setEnabled(!pending);
        cancel.setVisible(pending);
        status.setVisible(pending);
        for (Component suggestion : suggestions.getComponents()) suggestion.setEnabled(!pending);
        if (!pending && isShowing()) focusInput();
    }

    void clear() {
        transcript.removeAll();
        questionCount = 0;
        JPanel welcome = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 8));
        welcome.setOpaque(false);
        welcome.add(chip("시뮬레이션 결과 질의응답"));
        append(welcome);
        JPanel help = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        help.setOpaque(false);
        help.add(DashboardCard.label("혼잡도나 이동 인원을 조회하고 두 시점의 결과를 비교할 수 있습니다.",
                13, Theme.MUTED));
        append(help);
    }

    void addQuestion(String question, String simulationTime) {
        if (questionCount == 0) {
            transcript.removeAll();
            JPanel date = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 2));
            date.setOpaque(false);
            date.add(pill(simulationTime + " 시뮬레이션 기준 질의응답", Theme.RULE_SOFT, Theme.MUTED));
            append(date);
        }
        questionCount++;
        JPanel row = new JPanel(new BorderLayout(0, 6));
        row.setOpaque(false);
        JPanel meta = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        meta.setOpaque(false);
        meta.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 48));
        meta.add(pill("질문 시 화면 기준  " + simulationTime, Theme.ACCENT_WASH, Theme.ACCENT_DEEP));
        row.add(meta, BorderLayout.NORTH);
        JPanel bubble = new Surface(Theme.ACCENT_DEEP, Theme.ACCENT_DEEP, 26, new BorderLayout());
        bubble.setBorder(BorderFactory.createEmptyBorder(12, 18, 12, 18));
        bubble.add(new MessageText(question, Color.WHITE, 16, 520));
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        right.add(bubble);
        right.add(avatar("ME", Theme.RULE, Theme.INK));
        row.add(right, BorderLayout.CENTER);
        append(row);
        scrollToLatest();
    }

    void showAnswer(ChatAnswer answer) {
        boolean hasEvidence = !answer.getEvidence().isEmpty();
        String place = answer.getFirstQuery() == null ? "" : answer.getFirstQuery().getPlaceDisplayName();
        JPanel card = answerCard(answer.getSummary(), place, hasEvidence);
        if (hasEvidence) {
            JPanel evidence = new Surface(Theme.SUNKEN, Theme.RULE_SOFT, 16, new BorderLayout(0, 10));
            evidence.setBorder(BorderFactory.createEmptyBorder(13, 15, 13, 15));
            JPanel heading = new JPanel(new BorderLayout(8, 0));
            heading.setOpaque(false);
            JLabel context = DashboardCard.label("●  " + queryHeading(answer), 14, Theme.INK);
            context.setFont(Theme.sans(Font.BOLD, 14));
            heading.add(context, BorderLayout.CENTER);
            JButton toggle = button("조회 근거 펼치기", false);
            heading.add(toggle, BorderLayout.EAST);
            evidence.add(heading, BorderLayout.NORTH);
            if (answer.getLeadEvidence() != null) {
                evidence.add(evidenceMetrics(answer.getLeadEvidence()), BorderLayout.CENTER);
            }
            JPanel destinations = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 0));
            destinations.setOpaque(false);
            addDestination(destinations, answer.getFirstQuery(), answer.getSecondQuery() != null);
            addDestination(destinations, answer.getSecondQuery(), true);
            if (destinations.getComponentCount() > 0) evidence.add(destinations, BorderLayout.SOUTH);

            JPanel detail = new Surface(Theme.PANEL, Theme.RULE, 14, new BorderLayout(0, 7));
            detail.setBorder(BorderFactory.createEmptyBorder(11, 13, 12, 13));
            detail.add(DashboardCard.label("시뮬레이션 근거 및 출처", 12, Theme.MUTED), BorderLayout.NORTH);
            detail.add(new MessageText(answer.getEvidence(), Theme.INK, 12, 600), BorderLayout.CENTER);
            detail.setVisible(false);
            JPanel result = new JPanel(new BorderLayout(0, 9));
            result.setOpaque(false);
            result.add(evidence, BorderLayout.NORTH);
            result.add(detail, BorderLayout.CENTER);
            JLabel sourceLabel = DashboardCard.label(sourceDescription,
                    12, Theme.ACCENT_DEEP);
            JPanel source = new Surface(Theme.ACCENT_WASH, Theme.RULE, 12, new BorderLayout());
            source.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
            source.add(sourceLabel);
            result.add(source, BorderLayout.SOUTH);
            toggle.addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    detail.setVisible(!detail.isVisible());
                    toggle.setText(detail.isVisible() ? "조회 근거 접기" : "조회 근거 펼치기");
                    transcript.invalidate();
                    transcript.revalidate();
                    transcript.repaint();
                }
            });
            card.add(result, BorderLayout.SOUTH);
        }
        scrollToLatest();
    }

    void showNotice(String notice) {
        answerCard(notice, "", false);
        scrollToLatest();
    }

    private JPanel answerCard(String message, String place, boolean hasEvidence) {
        JPanel row = new JPanel(new BorderLayout(10, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 46));
        JPanel avatar = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        avatar.setOpaque(false);
        JPanel assistantAvatar = new Surface(Theme.ACCENT_DEEP, Theme.ACCENT_DEEP, 12, new BorderLayout());
        assistantAvatar.setPreferredSize(new Dimension(39, 39));
        JLabel mark = new JLabel(new AssistantIcon());
        mark.setHorizontalAlignment(SwingConstants.CENTER);
        assistantAvatar.add(mark);
        avatar.add(assistantAvatar);
        row.add(avatar, BorderLayout.WEST);

        JPanel content = new JPanel(new BorderLayout(0, 5));
        content.setOpaque(false);
        JPanel title = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        title.setOpaque(false);
        JLabel assistant = DashboardCard.label("CampusFlow 어시스턴트", 14, Theme.INK);
        assistant.setFont(Theme.sans(Font.BOLD, 14));
        title.add(assistant);
        if (hasEvidence) {
            title.add(pill("● 분석 완료", Theme.LOW_WASH, STATUS_INK));
        }
        content.add(title, BorderLayout.NORTH);
        JPanel card = new Surface(Theme.PANEL, Theme.RULE, 20, new BorderLayout(0, 13));
        card.setBorder(BorderFactory.createEmptyBorder(17, 21, 17, 21));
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
        return first.getPlaceDisplayName() + "  ·  " + queryTime(first) + " / " + queryTime(second);
    }

    private static JPanel evidenceMetrics(QueryEvidenceRow row) {
        JPanel metrics = new JPanel(new GridLayout(1, 0, 11, 0));
        metrics.setOpaque(false);
        String count = String.format(Locale.KOREA, "%,d명", row.getCount());
        if (row.isRatioAvailable()) {
            count += String.format(Locale.KOREA, " / %,d명", row.getCapacity());
        }
        metrics.add(metric(row.isWalk() ? row.getDisplayName() : row.getDisplayName() + " · 집계 인원",
                count, Theme.INK));
        if (!row.isWalk()) {
            String ratio = row.isRatioAvailable() ? String.format(Locale.ROOT, "%.1f%%", row.getRatio() * 100.0)
                    : "미정";
            Color color = row.isRatioAvailable() ? Theme.of(row.getLevel()) : Theme.MUTED;
            String label = row.getLevel() == null ? "점유율" : "점유율 · " + row.getLevel().getDescription();
            JPanel occupancy = metric(label, ratio, row.getLevel() == CongestionLevel.LOW ? STATUS_INK : Theme.INK);
            if (row.isRatioAvailable()) {
                JProgressBar fill = new JProgressBar(0, 100);
                fill.setUI(new BasicProgressBarUI());
                fill.setBorderPainted(false);
                fill.setBackground(Theme.RULE_SOFT);
                fill.setForeground(color);
                fill.setValue((int) Math.round(row.getRatio() * 100));
                fill.setPreferredSize(new Dimension(0, 4));
                fill.getAccessibleContext().setAccessibleName("점유율 " + ratio);
                occupancy.add(fill, BorderLayout.SOUTH);
            }
            metrics.add(occupancy);
        }
        return metrics;
    }

    private static JPanel metric(String label, String value, Color color) {
        JPanel card = new Surface(Theme.PANEL, Theme.RULE_SOFT, 12, new BorderLayout(0, 4));
        card.setBorder(BorderFactory.createEmptyBorder(10, 13, 10, 13));
        card.add(DashboardCard.label(label, 12, Theme.MUTED), BorderLayout.NORTH);
        JLabel measure = DashboardCard.label(value, 21, color);
        card.add(measure, BorderLayout.CENTER);
        return card;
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
        destinations.add(show);
    }

    private void addSuggestion(String label, final String question) {
        JButton suggestion = new ChatButton(label, false, true);
        suggestion.setFont(Theme.sans(Font.PLAIN, 12));
        suggestion.setForeground(Theme.INK);
        suggestion.setBorder(BorderFactory.createEmptyBorder(7, 12, 7, 12));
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

    private static JButton button(String text, boolean primary) {
        JButton button = new ChatButton(text, primary, false);
        button.setFont(Theme.sans(Font.BOLD, 12));
        button.setForeground(primary ? Color.WHITE : Theme.ACCENT_DEEP);
        button.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        return button;
    }

    static JPanel quickAskBar(QuestionField input, JButton submit) {
        JPanel bar = new Surface(Theme.SUNKEN, new Color(179, 204, 246), 15, new BorderLayout(8, 0));
        bar.setBorder(BorderFactory.createEmptyBorder(4, 12, 4, 4));
        JLabel icon = new JLabel();
        icon.setForeground(Theme.ACCENT_DEEP);
        icon.setIcon(new ChatIcon(icon));
        bar.add(icon, BorderLayout.WEST);
        input.setOpaque(false);
        input.setBorder(BorderFactory.createEmptyBorder(4, 1, 4, 3));
        bar.add(input, BorderLayout.CENTER);

        JButton clear = button("×", false);
        clear.getAccessibleContext().setAccessibleName("질문 입력 지우기");
        clear.setToolTipText("질문 입력 지우기");
        clear.setVisible(!input.getText().isEmpty());
        clear.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                input.setText("");
                input.requestFocusInWindow();
            }
        });
        input.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) { updateClear(); }

            @Override
            public void removeUpdate(DocumentEvent event) { updateClear(); }

            @Override
            public void changedUpdate(DocumentEvent event) { updateClear(); }

            private void updateClear() { clear.setVisible(input.getDocument().getLength() > 0); }
        });
        JPanel actions = new JPanel(new BorderLayout(5, 0));
        actions.setOpaque(false);
        actions.add(clear, BorderLayout.WEST);
        actions.add(submit, BorderLayout.EAST);
        bar.add(actions, BorderLayout.EAST);
        return bar;
    }

    private static JPanel avatar(String text, Color fill, Color color) {
        JPanel tile = new Surface(fill, fill, 34, new BorderLayout());
        JLabel initials = DashboardCard.label(text, 12, color);
        initials.setFont(Theme.sans(Font.BOLD, 12));
        initials.setHorizontalAlignment(SwingConstants.CENTER);
        tile.setPreferredSize(new Dimension(34, 34));
        tile.add(initials);
        return tile;
    }

    static final class ChatIcon implements Icon {
        private final Component owner;

        ChatIcon(Component owner) { this.owner = owner; }

        @Override
        public int getIconWidth() { return 16; }

        @Override
        public int getIconHeight() { return 16; }

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D copy = (Graphics2D) graphics.create();
            copy.translate(x, y);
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

    private static final class AssistantIcon implements Icon {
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

    private static JLabel chip(String text) {
        JLabel chip = DashboardCard.label(text, 11, Theme.ACCENT_DEEP);
        chip.setOpaque(true);
        chip.setBackground(Theme.ACCENT_WASH);
        chip.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        return chip;
    }

    /** 입력값과 분리된 안내문으로 빈 입력과 실제 질문을 구분한다. */
    static final class QuestionField extends JTextField {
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
            setFont(Theme.sans(Font.PLAIN, 17));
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
        public Dimension getPreferredSize() { return wrappedSize(this, 700); }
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

    private static final class Transcript extends JPanel implements Scrollable {
        private int gutter;

        Transcript() {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBackground(HISTORY);
            setViewportWidth(0);
        }

        void setViewportWidth(int width) {
            int inset = Math.max(CONVERSATION_GUTTER, (width - CONVERSATION_WIDTH) / 2);
            if (inset == gutter) return;
            gutter = inset;
            setBorder(BorderFactory.createEmptyBorder(12, gutter, 5, gutter));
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
