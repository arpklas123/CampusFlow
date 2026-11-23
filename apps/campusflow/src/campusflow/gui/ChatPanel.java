package campusflow.gui;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.JTextArea;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.RenderingHints;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

/** 기존 창의 오른쪽 영역에서 대화와 접이식 조회 근거를 표시한다. */
final class ChatPanel extends JPanel {
    interface QuestionHandler {
        void submit(String question);
        void cancel();
    }

    private final JPanel conversation = new ConversationPanel();
    private final JScrollPane conversationScroll;
    private final JPanel welcome;
    private final JTextArea questionInput = new JTextArea(2, 18);
    private final SendButton sendButton = new SendButton();
    private final List<JButton> promptButtons = new ArrayList<JButton>();
    private QuestionHandler questionHandler;
    private JPanel pendingRow;
    private boolean conversationStarted;
    private boolean busy;

    ChatPanel() {
        super(new BorderLayout(0, 8));
        setOpaque(true);
        setBackground(Theme.PANEL);
        setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        conversation.setLayout(new ConversationLayout());
        conversation.setOpaque(true);
        conversation.setBackground(Theme.PANEL);
        welcome = buildWelcome();
        conversation.add(welcome);
        conversationScroll = new JScrollPane(conversation,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        conversationScroll.setOpaque(true);
        conversationScroll.setBackground(Theme.PANEL);
        conversationScroll.setBorder(BorderFactory.createLineBorder(Theme.RULE));
        conversationScroll.getViewport().setOpaque(true);
        conversationScroll.getViewport().setBackground(Theme.PANEL);
        conversationScroll.getVerticalScrollBar().setUnitIncrement(16);
        conversationScroll.getVerticalScrollBar().setPreferredSize(new Dimension(12, 0));
        add(conversationScroll, BorderLayout.CENTER);
        add(buildPromptAndInput(), BorderLayout.SOUTH);
    }

    /** 첫 화면에만 채팅 아이콘을 두고 시작 문구를 나란히 표시한다. */
    private JPanel buildWelcome() {
        JPanel message = new JPanel(new BorderLayout(10, 0));
        message.setOpaque(false);
        message.setBorder(BorderFactory.createEmptyBorder(24, 8, 18, 8));
        JLabel title = DashboardCard.label("캠퍼스에 대해 무엇이 궁금하세요?", 14, Theme.INK);
        JLabel description = DashboardCard.label("혼잡도 조회와 두 시점 비교를 질문할 수 있어요.",
                10, Theme.MUTED);
        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        title.setAlignmentX(LEFT_ALIGNMENT);
        description.setAlignmentX(LEFT_ALIGNMENT);
        text.add(title);
        text.add(Box.createVerticalStrut(6));
        text.add(description);
        message.add(new WelcomeIcon(), BorderLayout.WEST);
        message.add(text, BorderLayout.CENTER);
        return message;
    }

    /** 예시 질문과 입력 칸을 패널 아래에 고정한다. */
    private JPanel buildPromptAndInput() {
        JPanel bottom = new JPanel(new BorderLayout(0, 5));
        bottom.setOpaque(false);
        bottom.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.RULE),
                BorderFactory.createEmptyBorder(9, 2, 0, 2)));
        bottom.add(buildPromptChoices(), BorderLayout.NORTH);
        bottom.add(buildComposer(), BorderLayout.SOUTH);
        return bottom;
    }

    /** 지원 질의 유형의 예시를 입력 칸 바로 위에 표시한다. */
    private JPanel buildPromptChoices() {
        JPanel choices = new JPanel(new BorderLayout(0, 2));
        choices.setOpaque(false);
        JLabel caption = DashboardCard.label("질문 예시", 9, Theme.MUTED);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        buttons.setOpaque(false);
        buttons.add(promptButton("현재 요약", "현재 선택 결과 요약해줘"));
        buttons.add(promptButton("시각 조회", "공학관 월요일 14:30 혼잡도 알려줘"));
        buttons.add(promptButton("시점 비교", "월요일 공학관 14:30과 15:00 비교해줘"));
        choices.add(caption, BorderLayout.NORTH);
        choices.add(buttons, BorderLayout.CENTER);
        return choices;
    }

    /** 예시를 선택하면 입력 칸에 채우며, 실제 전송은 보내기 버튼으로 한다. */
    private JButton promptButton(String label, String question) {
        JButton button = new PromptButton(label, question);
        promptButtons.add(button);
        button.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                questionInput.setText(question);
                questionInput.requestFocusInWindow();
                updateSendState();
            }
        });
        return button;
    }

    /** 둥근 입력 칸과 전송 버튼을 만들고 버튼 클릭을 질문 제출로 연결한다. */
    private JPanel buildComposer() {
        JPanel composer = new JPanel(new BorderLayout(6, 0));
        composer.setOpaque(false);
        questionInput.setLineWrap(true);
        questionInput.setWrapStyleWord(true);
        questionInput.setFont(Theme.sans(Font.PLAIN, 11f));
        questionInput.setForeground(Theme.INK);
        questionInput.setOpaque(false);
        questionInput.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
        questionInput.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent event) { updateSendState(); }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent event) { updateSendState(); }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent event) { updateSendState(); }
        });
        questionInput.addKeyListener(new java.awt.event.KeyAdapter() {
            @Override
            public void keyPressed(java.awt.event.KeyEvent event) {
                if (event.getKeyCode() == java.awt.event.KeyEvent.VK_ENTER
                        && event.isControlDown()) {
                    submitQuestion();
                    event.consume();
                }
            }
        });
        JScrollPane inputScroll = new JScrollPane(questionInput,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        inputScroll.setOpaque(false);
        inputScroll.setBorder(BorderFactory.createEmptyBorder());
        inputScroll.getViewport().setOpaque(false);
        inputScroll.setPreferredSize(new Dimension(0, 54));
        RoundedInput input = new RoundedInput(new BorderLayout());
        input.setBorder(BorderFactory.createEmptyBorder(6, 9, 6, 9));
        input.add(inputScroll, BorderLayout.CENTER);
        composer.add(input, BorderLayout.CENTER);

        sendButton.setEnabled(false);
        sendButton.setToolTipText("질문 보내기 (Ctrl+Enter)");
        sendButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                if (busy) {
                    if (questionHandler != null) questionHandler.cancel();
                } else {
                    submitQuestion();
                }
            }
        });
        composer.add(sendButton, BorderLayout.EAST);
        return composer;
    }

    /** 입력 문장이 있으면 전송 버튼을 켜고, 요청 중에는 비활성화한다. */
    private void updateSendState() {
        sendButton.setBusy(busy);
        sendButton.setToolTipText(busy ? "요청 취소" : "질문 보내기 (Ctrl+Enter)");
        sendButton.setEnabled(busy || !questionInput.getText().trim().isEmpty());
    }

    /** 질문을 대화에 추가한 뒤 프레임의 백그라운드 요청 처리기로 넘긴다. */
    private void submitQuestion() {
        String question = questionInput.getText().trim();
        if (busy || question.isEmpty()) return;
        questionInput.setText("");
        removeWelcome();
        addUserMessage(question);
        setBusy(true);
        if (questionHandler == null) {
            showError("질문 처리기가 아직 연결되지 않았어요.");
            return;
        }
        questionHandler.submit(question);
    }

    /** 프레임에서 질문 처리와 API 호출을 담당하는 핸들러를 연결한다. */
    void setQuestionHandler(QuestionHandler handler) {
        questionHandler = handler;
    }

    /** 답변 요약과 기본 접힘 상태의 조회 근거를 대화에 추가한다. */
    void showAnswer(String answer, String evidence) {
        showAnswer(answer, evidence, new ArrayList<NavigationAction>());
    }

    /** 답변 아래에 시뮬레이션 화면 이동 동작을 근거와 분리해 표시한다. */
    void showAnswer(String answer, String evidence, List<NavigationAction> navigationActions) {
        removePending();
        addAssistantMessage(answer);
        if (navigationActions != null && !navigationActions.isEmpty()) addNavigationActions(navigationActions);
        if (evidence != null && !evidence.trim().isEmpty()) addEvidence(evidence);
        setBusy(false);
        scrollToBottom();
    }

    /** 화면 이동 버튼의 문구와 동작을 보관한다. */
    static final class NavigationAction {
        private final String label;
        private final Runnable action;

        NavigationAction(String label, Runnable action) {
            this.label = label;
            this.action = action;
        }
    }

    private void addNavigationActions(List<NavigationAction> actions) {
        JPanel row = new JPanel();
        row.setLayout(new BoxLayout(row, BoxLayout.Y_AXIS));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(0, 3, 0, 26));
        for (final NavigationAction action : actions) {
            JButton button = new JButton(action.label);
            button.setHorizontalAlignment(JButton.LEFT);
            button.setAlignmentX(Component.LEFT_ALIGNMENT);
            button.setForeground(Theme.ACCENT_DEEP);
            button.setFont(Theme.sans(Font.PLAIN, 10f));
            button.setFocusPainted(false);
            button.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
            button.setContentAreaFilled(false);
            button.addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent event) { action.action.run(); }
            });
            row.add(button);
            row.add(Box.createVerticalStrut(2));
        }
        addTurn(row);
    }

    /** 안전한 오류 또는 조건 확인 안내를 대화에 추가한다. */
    void showError(String message) {
        removePending();
        addAssistantMessage(message);
        setBusy(false);
        scrollToBottom();
    }

    /** 취소된 요청의 진행 표시를 지우고 질문 입력을 다시 연다. */
    void showCancelled() {
        removePending();
        addAssistantMessage("요청을 취소했어요.");
        setBusy(false);
        scrollToBottom();
    }

    /** 요청 중 입력과 예시 선택을 막고 진행 안내를 표시한다. */
    private void setBusy(boolean value) {
        busy = value;
        questionInput.setEnabled(!value);
        for (JButton button : promptButtons) button.setEnabled(!value);
        if (value) {
            pendingRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            pendingRow.setOpaque(false);
            pendingRow.setBorder(BorderFactory.createEmptyBorder(0, 3, 5, 26));
            pendingRow.add(DashboardCard.label("답변을 준비하고 있어요…", 11, Theme.MUTED));
            conversation.add(pendingRow);
        } else removePending();
        updateSendState();
        conversation.revalidate();
        conversation.repaint();
        scrollToBottom();
    }

    /** 첫 질문 이후 시작 문구를 제거한다. */
    private void removeWelcome() {
        if (!conversationStarted) {
            conversation.remove(welcome);
            conversationStarted = true;
        }
    }

    /** 사용자의 질문을 오른쪽 말풍선으로 추가한다. */
    private void addUserMessage(String message) {
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 18));
        RoundedBubble bubble = new RoundedBubble(Theme.SUNKEN);
        JTextArea content = textArea(message, 11, Theme.INK);
        sizeMessage(content, message, maxUserMessageWidth());
        bubble.add(content, BorderLayout.CENTER);
        row.add(bubble, BorderLayout.EAST);
        addTurn(row);
    }

    /** 한글 글꼴의 실제 픽셀 폭으로 질문 말풍선의 줄 수와 너비를 맞춘다. */
    private int maxMessageWidth() {
        int viewportWidth = conversationScroll.getViewport().getWidth();
        if (viewportWidth <= 0) viewportWidth = 360;
        return Math.max(100, viewportWidth - 76);
    }

    /** 짧은 질문은 한 줄로, 긴 질문은 두 줄 이상으로 표시할 수 있게 폭을 제한한다. */
    private int maxUserMessageWidth() {
        int viewportWidth = conversationScroll.getViewport().getWidth();
        if (viewportWidth <= 0) viewportWidth = 360;
        return Math.max(120, viewportWidth - 38);
    }

    private void sizeMessage(JTextArea content, String message, int maxTextWidth) {
        java.awt.FontMetrics metrics = content.getFontMetrics(content.getFont());
        int textWidth = 1;
        int visualLines = 0;
        for (String line : message.split("\\R", -1)) {
            int lineWidth = metrics.stringWidth(line);
            int lineBoxWidth = Math.min(maxTextWidth, lineWidth + 20);
            int lineUsableWidth = Math.max(80, lineBoxWidth - 4);
            textWidth = Math.max(textWidth, lineBoxWidth);
            int pixelLines = Math.max(1, (lineWidth + lineUsableWidth - 1) / lineUsableWidth);
            int charactersPerLine = Math.max(1,
                    lineUsableWidth / Math.max(1, metrics.charWidth('한')));
            int koreanLines = Math.max(1, (line.length() + charactersPerLine - 1) / charactersPerLine);
            visualLines += Math.max(pixelLines, koreanLines);
        }
        content.setColumns(1);
        content.setRows(Math.min(12, Math.max(1, visualLines)));
        content.setPreferredSize(new Dimension(textWidth,
                Math.max(metrics.getHeight(), visualLines * metrics.getHeight()) + 8));
    }

    /** 답변을 아이콘 없이 왼쪽 대화 흐름에 표시한다. */
    private void addAssistantMessage(String message) {
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(0, 3, 0, 26));
        RoundedBubble bubble = new RoundedBubble(Theme.PANEL, Theme.RULE);
        JTextArea content = textArea(message, 12, Theme.INK);
        sizeMessage(content, message, maxMessageWidth());
        bubble.add(content, BorderLayout.CENTER);
        row.add(bubble, BorderLayout.WEST);
        addTurn(row);
    }

    /** 조회 근거를 접고 펼 수 있는 텍스트 영역으로 추가한다. */
    private void addEvidence(String evidence) {
        JPanel section = new JPanel(new BorderLayout(0, 5));
        section.setOpaque(false);
        section.setBorder(BorderFactory.createEmptyBorder(0, 3, 0, 26));
        JButton toggle = new JButton("조회 근거 보기");
        toggle.setHorizontalAlignment(JButton.LEFT);
        toggle.setForeground(Theme.ACCENT_DEEP);
        toggle.setFont(Theme.sans(Font.PLAIN, 10f));
        toggle.setFocusPainted(false);
        toggle.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
        toggle.setContentAreaFilled(false);
        JTextArea details = textArea(cleanEvidence(evidence), 10, Theme.MUTED);
        details.setFont(Theme.sans(Font.PLAIN, 10f));
        details.setEditable(false);
        details.setBackground(Theme.SUNKEN);
        details.setOpaque(true);
        JScrollPane detailScroll = new JScrollPane(details,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        detailScroll.setBorder(BorderFactory.createLineBorder(Theme.RULE_SOFT));
        detailScroll.setPreferredSize(new Dimension(0, 132));
        detailScroll.setVisible(false);
        toggle.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                boolean visible = !detailScroll.isVisible();
                detailScroll.setVisible(visible);
                toggle.setText(visible ? "조회 근거 접기" : "조회 근거 보기");
                section.revalidate();
                conversation.revalidate();
                conversation.repaint();
                if (visible) scrollToBottom();
            }
        });
        section.add(toggle, BorderLayout.NORTH);
        section.add(detailScroll, BorderLayout.CENTER);
        addTurn(section);
    }

    /** 엔진 내부 식별자 대신 출처와 사람이 읽는 집계 근거만 표시한다. */
    private String cleanEvidence(String evidence) {
        StringBuilder visible = new StringBuilder();
        for (String line : evidence.split("\\R")) {
            if (line.startsWith("조회 식별자:")) continue;
            String cleaned = line.replaceAll(" \\[ID: [^]]+\\]", "");
            visible.append(cleaned).append('\n');
        }
        return visible.toString().trim();
    }

    /** 대화 항목을 일정한 간격으로 추가한다. */
    private void addTurn(JPanel row) {
        conversation.add(row);
        conversation.add(Box.createVerticalStrut(11));
        conversation.revalidate();
        conversation.repaint();
        scrollToBottom();
    }

    /** 요청 중 안내 문구가 남지 않도록 제거한다. */
    private void removePending() {
        if (pendingRow != null) {
            conversation.remove(pendingRow);
            pendingRow = null;
        }
    }

    /** 긴 대화의 최신 항목이 보이도록 스크롤한다. */
    private void scrollToBottom() {
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                conversation.revalidate();
                conversationScroll.revalidate();
                conversationScroll.validate();
                SwingUtilities.invokeLater(new Runnable() {
                    @Override
                    public void run() {
                        javax.swing.JScrollBar bar = conversationScroll.getVerticalScrollBar();
                        bar.setValue(bar.getMaximum());
                    }
                });
            }
        });
    }

    /** 줄바꿈되는 읽기 전용 메시지 영역을 만든다. */
    private JTextArea textArea(String text, int fontSize, Color color) {
        int lines = Math.max(1, text.split("\\R", -1).length + text.length() / 16);
        JTextArea area = new JTextArea(text, Math.min(12, lines), 27);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(Theme.sans(Font.PLAIN, fontSize));
        area.setForeground(color);
        area.setOpaque(false);
        area.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
        area.setFocusable(false);
        return area;
    }

    /** 둥근 사용자 말풍선과 입력 칸의 공통 표면을 그린다. */
    private static class RoundedBubble extends JPanel {
        private final Color fill;
        private final Color outline;

        RoundedBubble(Color fill) {
            this(fill, null);
        }

        RoundedBubble(Color fill, Color outline) {
            super(new BorderLayout());
            this.fill = fill;
            this.outline = outline;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(7, 10, 7, 10));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(fill);
            g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
            if (outline != null) {
                g.setColor(outline);
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    /** 환영 문구에만 사용하는 작은 말풍선 아이콘이다. */
    private static final class WelcomeIcon extends JPanel {
        WelcomeIcon() {
            setOpaque(false);
            setPreferredSize(new Dimension(34, 34));
            setMinimumSize(new Dimension(34, 34));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Theme.ACCENT_WASH);
            g.fill(new RoundRectangle2D.Float(0, 0, 34, 34, 12, 12));
            g.setColor(Theme.ACCENT_DEEP);
            g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.drawRoundRect(7, 7, 20, 15, 6, 6);
            g.drawLine(12, 21, 10, 26);
            g.drawLine(10, 26, 17, 22);
            g.fillOval(12, 13, 2, 2);
            g.fillOval(17, 13, 2, 2);
            g.fillOval(22, 13, 2, 2);
            g.dispose();
        }
    }

    /** 뷰포트 너비에 맞춰 자식 말풍선과 텍스트가 스크롤바 아래로 넘치지 않게 한다. */
    private static final class ConversationPanel extends JPanel implements Scrollable {
        ConversationPanel() { super(); }

        @Override
        public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return Math.max(16, visibleRect.height - 16);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() { return true; }

        @Override
        public boolean getScrollableTracksViewportHeight() { return false; }
    }

    /** 대화의 각 행을 뷰포트 전체 너비로 배치해 좌·우 정렬 기준을 고정한다. */
    private static final class ConversationLayout implements LayoutManager {
        @Override
        public void addLayoutComponent(String name, Component component) { }

        @Override
        public void removeLayoutComponent(Component component) { }

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            Insets insets = parent.getInsets();
            int width = 0;
            int height = 0;
            for (Component component : parent.getComponents()) {
                Dimension preferred = component.getPreferredSize();
                width = Math.max(width, preferred.width);
                height += preferred.height;
            }
            return new Dimension(width + insets.left + insets.right,
                    height + insets.top + insets.bottom);
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            Insets insets = parent.getInsets();
            return new Dimension(insets.left + insets.right, insets.top + insets.bottom);
        }

        @Override
        public void layoutContainer(Container parent) {
            Insets insets = parent.getInsets();
            int width = Math.max(0, parent.getWidth() - insets.left - insets.right);
            int y = insets.top;
            for (Component component : parent.getComponents()) {
                Dimension preferred = component.getPreferredSize();
                component.setBounds(insets.left, y, width, preferred.height);
                y += preferred.height;
            }
        }
    }

    /** 질문 유형을 작은 테두리 버튼으로 보여주고 전체 질문은 툴팁에 둔다. */
    private static final class PromptButton extends JButton {
        PromptButton(String label, String question) {
            super(label);
            setToolTipText(question);
            setHorizontalAlignment(JButton.CENTER);
            setFont(Theme.sans(Font.PLAIN, 9f));
            setForeground(Theme.ACCENT_DEEP);
            setFocusPainted(false);
            setBorderPainted(false);
            setContentAreaFilled(false);
            setOpaque(false);
            setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
            setMargin(new Insets(5, 8, 5, 8));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(getModel().isRollover() ? Theme.ACCENT_WASH : Theme.PANEL);
            g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 9, 9);
            g.setColor(Theme.RULE);
            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 9, 9);
            g.dispose();
            super.paintComponent(graphics);
        }

    }

    /** 입력 영역을 둥근 테두리로 감싼다. */
    private static final class RoundedInput extends RoundedBubble {
        RoundedInput(java.awt.LayoutManager layout) {
            super(Theme.PANEL);
            setLayout(layout);
            setBorder(BorderFactory.createEmptyBorder(6, 9, 6, 9));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Theme.PANEL);
            g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 18, 18);
            g.setColor(Theme.RULE);
            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 18, 18);
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    /** 밝은 화살표와 둥근 사각형 배경을 그리는 전송 버튼. */
    private static final class SendButton extends JButton {
        private boolean busy;

        SendButton() {
            super("");
            setFocusPainted(false);
            setBorderPainted(false);
            setContentAreaFilled(false);
            setOpaque(false);
            setPreferredSize(new Dimension(34, 34));
            setBorder(BorderFactory.createEmptyBorder());
        }

        void setBusy(boolean busy) {
            this.busy = busy;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Theme.ACCENT_DEEP);
            g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 9, 9);
            g.setColor(Color.WHITE);
            int centerX = getWidth() / 2;
            int centerY = getHeight() / 2;
            if (busy) {
                g.fillRoundRect(centerX - 4, centerY - 4, 8, 8, 2, 2);
            } else {
                g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.drawLine(centerX, centerY + 6, centerX, centerY - 5);
                g.drawLine(centerX, centerY - 5, centerX - 5, centerY);
                g.drawLine(centerX, centerY - 5, centerX + 5, centerY);
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }

}
