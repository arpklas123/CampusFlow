package campusflow.gui;

import campusflow.io.ReportGenerator;
import campusflow.io.SunmoonChat;
import campusflow.model.Building;
import campusflow.model.CampusLayout;
import campusflow.model.Days;
import campusflow.model.Link;
import campusflow.model.Schedule;
import campusflow.simulation.DaySeries;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.SimulationSnapshot;
import campusflow.simulation.query.QueryDataContext;
import campusflow.simulation.query.QueryExplanation;
import campusflow.simulation.query.QueryFlow;
import campusflow.simulation.query.QueryPrompt;
import campusflow.simulation.query.QueryScreenContext;
import campusflow.simulation.query.QueryService;
import campusflow.simulation.query.QueryValidator;
import campusflow.simulation.query.ValidatedQuery;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.text.SimpleDateFormat;
import java.time.Clock;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Date;
import java.util.TimeZone;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutionException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;

/**
 * 메인 창.
 *
 * 기존 지도와 엔진을 유지하고 대시보드 셸만 구성한다. 전환축은 집계 단위 하나뿐이다 —
 * 건물 뷰와 층 뷰로 같은 시점을 비교한다. 수업과 이동을 별도 화면으로 나누지 않는다.
 */
public class CampusFlowFrame extends JFrame {
    /** 재생 한 번에 넘기는 캠퍼스 시간(분). */
    private static final int STEP_MINUTES = 1;

    /** 실제 안내창을 테스트에서 기록용 콜백으로 대체한다. */
    public interface TimeNotice {
        void show(String message);
    }

    private static final double[] SPEEDS = {1, 1.5, 2, 4, 12};

    private final SimulationEngine engine;
    private final QueryPrompt queryPrompt;
    private final QueryFlow queryFlow;
    private final SunmoonChat sunmoonChat;
    private final Clock campusClock;
    private final TimeNotice timeNotice;
    private final CampusMapPanel mapPanel;
    private final FloorStackPanel floorPanel;
    private final StatsPanel statsPanel;
    private final TimelinePanel timelinePanel;
    private final JScrollPane floorScroll;
    private final CardLayout stageLayout = new CardLayout();
    private final JPanel stage = new JPanel(stageLayout);

    private final JLabel clockLabel = new JLabel();
    private final JLabel dayLabel = new JLabel();
    private final JLabel timeLabel = new JLabel();
    private final JLabel phaseLabel = new JLabel();
    private final JLabel peakLabel = new JLabel();
    private final JLabel startupNoticeLabel = new JLabel();
    private final JButton playButton;
    private final JButton speedButton;
    private final JButton backButton;
    private final JButton currentTimeButton = new RoundedButton("현재 시각으로", false);
    private final Map<String, ViewButton> dayButtons = new HashMap<String, ViewButton>();
    private final Map<String, ViewButton> viewButtons = new HashMap<String, ViewButton>();
    private final Map<String, DaySeries> seriesCache = new HashMap<String, DaySeries>();
    private final Map<Integer, ViewButton> hourButtons = new HashMap<Integer, ViewButton>();
    private final Set<String> pendingSeries = new HashSet<String>();
    private SwingWorker<ChatAnswer, Void> chatWorker;

    private final Timer timer;
    private final Timer clockTimer;
    private final Timer minimumSizeTimer;
    private String currentDay;
    private int currentMinutes;
    private String mode = "map";
    private String detailOrigin = "floor";
    private int speedIndex = 3;
    private SimulationSnapshot snapshot;

    public CampusFlowFrame(SimulationEngine engine, CampusLayout layout) {
        this(engine, layout, Clock.system(ZoneId.of("Asia/Seoul")));
    }

    /** 시작 시각을 고정해 GUI의 날짜·경계 동작을 검증할 수 있다. */
    public CampusFlowFrame(SimulationEngine engine, CampusLayout layout, Clock clock) {
        this(engine, layout, clock, new TimeNotice() {
            @Override
            public void show(String message) {
                JOptionPane.showMessageDialog(null, message, "요일 데이터 안내", JOptionPane.INFORMATION_MESSAGE);
            }
        });
    }

    public CampusFlowFrame(SimulationEngine engine, CampusLayout layout, Clock clock, TimeNotice timeNotice) {
        super("CampusFlow — 시간표 기반 캠퍼스 혼잡도 시뮬레이션");
        this.engine = engine;
        this.queryPrompt = new QueryPrompt(engine.getCampus(), layout, engine.getStudents());
        this.queryFlow = new QueryFlow(new QueryValidator(engine.getCampus(), layout),
                new QueryService(engine.getCampus(), engine, engine.getCongestionAnalyzer(),
                        QueryDataContext.localCsv(), layout));
        this.sunmoonChat = new SunmoonChat(repositoryRoot());
        this.campusClock = clock.withZone(ZoneId.of("Asia/Seoul"));
        this.timeNotice = timeNotice;
        initializeTime(ZonedDateTime.now(campusClock));

        this.mapPanel = new CampusMapPanel(engine.getCampus(), layout,
                engine.getCongestionAnalyzer());
        this.floorPanel = new FloorStackPanel(engine.getCampus(), engine.getCongestionAnalyzer());
        this.statsPanel = new StatsPanel(engine.getCampus(), engine.getCongestionAnalyzer(),
                engine.getStudents().size(), layout);
        this.timelinePanel = new TimelinePanel();
        this.floorScroll = new JScrollPane(floorPanel);
        this.playButton = new RoundedButton("재생", true);
        this.speedButton = new RoundedButton(speedText(), false);
        this.backButton = new RoundedButton("← 전체 건물", false);

        this.timer = new Timer((int) Math.round(200.0 / SPEEDS[speedIndex]), new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                step(STEP_MINUTES);
            }
        });

        final SimpleDateFormat clockFormat = new SimpleDateFormat("HH:mm:ss");
        clockFormat.setTimeZone(TimeZone.getTimeZone("Asia/Seoul"));
        clockLabel.setText("현재 시각 " + clockFormat.format(Date.from(campusClock.instant())));
        clockTimer = new Timer(1000, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                clockLabel.setText("현재 시각 " + clockFormat.format(Date.from(campusClock.instant())));
            }
        });
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) { stopTimers(); }
        });
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout());
        getContentPane().setBackground(DashboardCard.BACKGROUND);
        buildLayout();
        wireActions();

        refresh();
        requestSeries(currentDay);
        setMinimumSize(new Dimension(1280, 800));
        minimumSizeTimer = new Timer(180, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                if (!isDisplayable() || (getExtendedState() & JFrame.ICONIFIED) != 0) return;
                Dimension minimum = getMinimumSize();
                int width = Math.max(getWidth(), minimum.width);
                int height = Math.max(getHeight(), minimum.height);
                if (width != getWidth() || height != getHeight()) setSize(width, height);
            }
        });
        minimumSizeTimer.setRepeats(false);
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                Dimension minimum = getMinimumSize();
                if ((getExtendedState() & JFrame.ICONIFIED) != 0
                        || (getWidth() >= minimum.width && getHeight() >= minimum.height)) {
                    minimumSizeTimer.stop();
                    return;
                }
                // 크기 변경 이벤트마다 setSize를 호출하면 Windows의 드래그와 충돌한다.
                // 이벤트가 멈춘 뒤 한 번만 보정한다.
                minimumSizeTimer.restart();
            }
        });
        setPreferredSize(new Dimension(1440, 960));
        pack();
        setLocationRelativeTo(null);
        clockTimer.start();
    }

    // ────────────────────────────── 구성

    private String speedText() {
        double speed = SPEEDS[speedIndex];
        return (speed == (int) speed ? Integer.toString((int) speed) : Double.toString(speed)) + "×";
    }

    private void initializeTime(ZonedDateTime now) {
        int day = now.getDayOfWeek().getValue();
        if (day > Days.all().size()) {
            timeNotice.show("일요일 데이터가 없습니다.\n월요일의 현재 시각으로 대체 표시합니다.\n조회 범위 밖이면 시작 또는 종료 시각을 적용합니다.");
        }
        currentDay = day <= Days.all().size() ? Days.all().get(day - 1) : Days.MONDAY;
        int requestedMinutes = now.getHour() * 60 + now.getMinute();
        currentMinutes = Math.max(engine.getDayStartMinutes(),
                Math.min(engine.getDayEndMinutes(), requestedMinutes));
        String notice = day > Days.all().size() ? "일요일 데이터 없음 · 월요일로 대체했습니다. " : "";
        if (currentMinutes != requestedMinutes) {
            notice += "조회 가능 범위 밖이므로 "
                    + (requestedMinutes < engine.getDayStartMinutes() ? "시작" : "종료")
                    + " 시각으로 이동했습니다. ";
        }
        if (!notice.isEmpty()) notice += "적용: " + currentDay + "요일 " + Schedule.formatTime(currentMinutes);
        startupNoticeLabel.setText(notice.trim());
        startupNoticeLabel.setVisible(!notice.isEmpty());
    }

    private void moveToCurrentTime() {
        setPlaying(false);
        initializeTime(ZonedDateTime.now(campusClock));
        String notice = startupNoticeLabel.getText();
        setDay(currentDay);
        startupNoticeLabel.setText(notice);
        startupNoticeLabel.setVisible(!notice.isEmpty());
    }

    private void stopTimers() {
        timer.stop();
        clockTimer.stop();
        minimumSizeTimer.stop();
    }

    @Override
    public void dispose() {
        stopTimers();
        super.dispose();
    }

    private void buildLayout() {
        add(buildTopBar(), BorderLayout.NORTH);
        floorScroll.setBorder(BorderFactory.createEmptyBorder());
        floorScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        floorScroll.getVerticalScrollBar().setUnitIncrement(18);
        floorScroll.getViewport().setBackground(Theme.GROUND);
        stage.add(mapPanel, "map");
        stage.add(floorScroll, "floor");

        DashboardCard mapCard = new DashboardCard(new BorderLayout(0, 10));
        JPanel tools = new JPanel(new BorderLayout(12, 0));
        tools.setOpaque(false);
        tools.add(buildViewSwitch(), BorderLayout.WEST);
        JPanel trailing = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        trailing.setOpaque(false);
        trailing.add(DashboardCard.label("여유 <50%   ·   보통 50~80% 미만   ·   혼잡 ≥80%", 11, Theme.MUTED));
        backButton.setVisible(false);
        trailing.add(backButton);
        tools.add(trailing, BorderLayout.EAST);
        mapCard.add(tools, BorderLayout.NORTH);
        mapCard.add(stage, BorderLayout.CENTER);

        JScrollPane analysis = new JScrollPane(statsPanel);
        analysis.setBorder(BorderFactory.createEmptyBorder());
        analysis.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        analysis.getVerticalScrollBar().setUnitIncrement(18);
        analysis.getViewport().setBackground(DashboardCard.BACKGROUND);
        analysis.setPreferredSize(new Dimension(320, 0));
        analysis.setMinimumSize(new Dimension(300, 0));
        JPanel main = new JPanel(new BorderLayout(16, 0));
        main.setOpaque(false);
        main.add(mapCard, BorderLayout.CENTER);
        main.add(buildSidePanel(analysis), BorderLayout.EAST);

        JPanel body = new JPanel(new BorderLayout(0, 16));
        body.setOpaque(false);
        body.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));
        body.add(statsPanel.getSummaryPanel(), BorderLayout.NORTH);
        body.add(main, BorderLayout.CENTER);
        body.add(buildTimelineBar(), BorderLayout.SOUTH);
        add(body, BorderLayout.CENTER);
    }

    /** 기존 폭 안에서 분석과 질의응답을 둥근 탭으로 전환한다. */
    private JPanel buildSidePanel(final JScrollPane analysis) {
        final CardLayout sideLayout = new CardLayout();
        JPanel content = new JPanel(sideLayout);
        content.setOpaque(true);
        content.setBackground(Theme.PANEL);
        content.add(analysis, "analysis");
        final ChatPanel chatPanel = new ChatPanel();
        chatPanel.setQuestionHandler(new ChatPanel.QuestionHandler() {
            @Override
            public void submit(String question) {
                submitChatQuestion(chatPanel, question);
            }

            @Override
            public void cancel() {
                cancelChatQuestion();
            }
        });
        content.add(chatPanel, "chat");

        final ViewButton analysisTab = new ViewButton("분석");
        final ViewButton chatTab = new ViewButton("질의응답");
        analysisTab.setActive(true);
        chatTab.setActive(false);
        analysisTab.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                analysisTab.setActive(true);
                chatTab.setActive(false);
                sideLayout.show(content, "analysis");
            }
        });
        chatTab.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                analysisTab.setActive(false);
                chatTab.setActive(true);
                sideLayout.show(content, "chat");
            }
        });

        JPanel tabs = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        tabs.setOpaque(false);
        tabs.add(analysisTab);
        tabs.add(chatTab);
        JPanel side = new JPanel(new BorderLayout(0, 9));
        side.setOpaque(false);
        side.add(tabs, BorderLayout.NORTH);
        side.add(content, BorderLayout.CENTER);
        side.setPreferredSize(new Dimension(320, 0));
        side.setMinimumSize(new Dimension(300, 0));
        return side;
    }

    /** 질문 해석과 기존 엔진 조회를 백그라운드에서 실행해 EDT 정지를 막는다. */
    private void submitChatQuestion(final ChatPanel panel, final String question) {
        if (chatWorker != null && !chatWorker.isDone()) return;
        final String screenDay = currentDay;
        final int screenMinutes = currentMinutes;
        final QueryScreenContext screen = contextForView(mode, screenDay, screenMinutes,
                floorPanel.getFocused(), mapPanel.getSelectedWalkLink());
        chatWorker = new SwingWorker<ChatAnswer, Void>() {
            @Override
            protected ChatAnswer doInBackground() throws Exception {
                String interpretationPrompt = queryPrompt.build(question);
                String conditionJson = sunmoonChat.complete(interpretationPrompt).trim();
                if (conditionJson.startsWith("확인 필요:")) {
                    return new ChatAnswer(conditionJson.substring("확인 필요:".length()).trim(), "");
                }
                QueryFlow.ChatAnswer answer = queryFlow.answerForChat(conditionJson, screen);
                String response = explainOrFallback(answer);
                return new ChatAnswer(response, answer.getEvidence(),
                        answer.getFirstQuery(), answer.getSecondQuery());
            }

            @Override
            protected void done() {
                try {
                    ChatAnswer answer = get();
                    if (answer.evidence.isEmpty()) panel.showError(answer.text);
                    else panel.showAnswer(answer.text, answer.evidence, navigationActions(answer));
                } catch (CancellationException cancelled) {
                    panel.showCancelled();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    panel.showError("요청이 중단됐어요. 다시 질문해 주세요.");
                } catch (ExecutionException failure) {
                    Throwable cause = failure.getCause();
                    if (cause instanceof IllegalArgumentException) {
                        panel.showError(cause.getMessage());
                    } else if (cause instanceof IllegalStateException) {
                        panel.showError(cause.getMessage());
                    } else if (cause instanceof java.io.IOException) {
                        String message = cause.getMessage();
                        if (message != null && message.startsWith("LLM API 요청 실패: HTTP ")) {
                            panel.showError("LLM API가 " + message.substring("LLM API 요청 실패: ".length())
                                    + " 응답했어요. 발급된 모델 접근 권한과 요청 한도를 확인해 주세요.");
                        } else {
                            panel.showError("LLM API 연결 또는 응답 처리에 실패했어요. 네트워크와 API 주소를 확인해 주세요.");
                        }
                    } else {
                        panel.showError("LLM API 요청에 실패했어요. 연결과 설정을 확인해 주세요.");
                    }
                } finally {
                    if (chatWorker == this) chatWorker = null;
                }
            }
        };
        chatWorker.execute();
    }

    /** 숨겨진 뷰의 이전 선택이 현재 질의의 화면 선택을 덮지 않도록 한다. */
    private static QueryScreenContext contextForView(String viewMode, String day, int minutes,
                                                     Building focusedBuilding, Link selectedWalk) {
        if ("floor".equals(viewMode)) {
            return new QueryScreenContext(day, minutes, focusedBuilding, null, null);
        }
        if ("map".equals(viewMode)) {
            return new QueryScreenContext(day, minutes, null, null, selectedWalk);
        }
        return new QueryScreenContext(day, minutes);
    }

    /** 조회 근거를 설명 API로 검증해 요약하고, 실패하면 기존 정형 요약을 사용한다. */
    private String explainOrFallback(QueryFlow.ChatAnswer answer) throws InterruptedException {
        String evidence = answer.getEvidence();
        if (evidence == null || evidence.isBlank()) return answer.getSummary();
        try {
            String explanation = sunmoonChat.complete(QueryExplanation.prompt(evidence)).trim();
            if (QueryExplanation.validationFailure(evidence, explanation) == null) return explanation;
        } catch (java.io.IOException | IllegalArgumentException | IllegalStateException failure) {
            // 설명 요청 실패는 이미 계산·검증된 로컬 요약을 유지한다.
        }
        return answer.getSummary();
    }

    /** 현재 LLM 요청을 중단하고 화면은 SwingWorker 완료 처리에서 복구한다. */
    private void cancelChatQuestion() {
        SwingWorker<ChatAnswer, Void> worker = chatWorker;
        if (worker != null && !worker.isDone()) worker.cancel(true);
    }

    /** .env.example의 존재만 확인해 앱 실행 위치에서 저장소 루트를 찾는다. */
    private static Path repositoryRoot() {
        Path current = Path.of("").toAbsolutePath().normalize();
        if (Files.isRegularFile(current.resolve(".env.example"))) return current;
        Path parent = current.resolve("../..").normalize();
        if (Files.isRegularFile(parent.resolve(".env.example"))) return parent;
        return current;
    }

    /** 채팅 답변과 접이식 조회 근거를 EDT로 전달한다. */
    private static final class ChatAnswer {
        private final String text;
        private final String evidence;
        private final ValidatedQuery firstQuery;
        private final ValidatedQuery secondQuery;

        ChatAnswer(String text, String evidence) {
            this(text, evidence, null, null);
        }

        ChatAnswer(String text, String evidence, ValidatedQuery firstQuery, ValidatedQuery secondQuery) {
            this.text = text;
            this.evidence = evidence;
            this.firstQuery = firstQuery;
            this.secondQuery = secondQuery;
        }
    }

    private List<ChatPanel.NavigationAction> navigationActions(final ChatAnswer answer) {
        List<ChatPanel.NavigationAction> actions = new java.util.ArrayList<ChatPanel.NavigationAction>();
        addNavigationAction(actions, answer.firstQuery);
        addNavigationAction(actions, answer.secondQuery);
        return actions;
    }

    private void addNavigationAction(List<ChatPanel.NavigationAction> actions, final ValidatedQuery query) {
        if (query == null || query.getBuilding() == null) return;
        String label = query.getDay() + "요일 " + Schedule.formatTime(query.getTimeMinutes())
                + " · " + query.getPlaceDisplayName() + " 화면에서 보기";
        actions.add(new ChatPanel.NavigationAction(label, new Runnable() {
            @Override
            public void run() { navigateToQuery(query); }
        }));
    }

    /** 검증된 조회 시점과 건물 또는 보행로를 기존 화면 상태에 반영한다. */
    private void navigateToQuery(ValidatedQuery query) {
        setPlaying(false);
        startupNoticeLabel.setVisible(false);
        currentMinutes = query.getTimeMinutes();
        if (!query.getDay().equals(currentDay)) setDay(query.getDay());
        else refresh();

        if (query.getSelectedLink() != null
                && query.getSelectedLink().getType() == campusflow.model.LinkType.WALK) {
            floorPanel.setFocused(null);
            mapPanel.setSelectedWalkLink(query.getSelectedLink());
            setMode("map");
            return;
        }
        mapPanel.setSelectedWalkLink(null);
        setMode("map");
        detailOrigin = "map";
        floorPanel.setFocused(query.getBuilding());
        setMode("floor");
    }

    private JPanel buildTopBar() {
        JPanel bar = new JPanel(new BorderLayout(20, 0));
        bar.setBackground(Theme.PANEL);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.RULE),
                BorderFactory.createEmptyBorder(14, 22, 14, 22)));
        JPanel brand = new JPanel(new BorderLayout(0, 3));
        brand.setOpaque(false);
        brand.add(DashboardCard.label("CampusFlow", 20, Theme.ACCENT_DEEP), BorderLayout.NORTH);
        brand.add(DashboardCard.label("캠퍼스 혼잡도 · 시간표 기반 시뮬레이션", 11, Theme.MUTED), BorderLayout.SOUTH);
        bar.add(brand, BorderLayout.WEST);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 16, 0));
        actions.setOpaque(false);
        int elevatorCount = engine.getCampus().getElevators().size();
        JLabel elevatorStatus = DashboardCard.label(elevatorCount == 0 ? "엘리베이터 미적용"
                : "엘리베이터 " + elevatorCount + "대 · 평균 대기", 11, Theme.MUTED);
        elevatorStatus.setToolTipText(elevatorCount == 0 ? "정차 층과 시간 설정을 확정한 호기부터 적용합니다."
                : "호기별 정원은 참고값이며 실제 배차와 만원 미탑승은 계산하지 않습니다.");
        actions.add(elevatorStatus);
        clockLabel.setFont(Theme.mono(Font.PLAIN, 13f));
        clockLabel.setForeground(Theme.INK);
        actions.add(clockLabel);
        JButton save = new RoundedButton("결과 저장", true);
        save.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) { saveResult(); }
        });
        actions.add(save);
        bar.add(actions, BorderLayout.EAST);
        return bar;
    }

    private JPanel buildPlaybackControls() {
        JPanel controls = new JPanel(new BorderLayout(12, 0));
        controls.setOpaque(false);
        controls.add(buildDaySwitch(), BorderLayout.WEST);
        JPanel time = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
        time.setOpaque(false);
        time.add(DashboardCard.label("시뮬레이션 시각", 11, Theme.MUTED));
        dayLabel.setFont(Theme.sans(Font.BOLD, 14f));
        dayLabel.setForeground(Theme.ACCENT_DEEP);
        time.add(dayLabel);
        timeLabel.setFont(Theme.mono(Font.BOLD, 25f));
        timeLabel.setForeground(Theme.INK);
        time.add(timeLabel);
        phaseLabel.setFont(Theme.sans(Font.PLAIN, 11f));
        phaseLabel.setForeground(Theme.MUTED);
        time.add(phaseLabel);
        controls.add(time, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        JButton previous = new RoundedButton("-", false);
        previous.setToolTipText("이전 1분으로 이동");
        previous.getAccessibleContext().setAccessibleName("이전 1분으로 이동");
        previous.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) { setPlaying(false); step(-STEP_MINUTES); }
        });
        JButton next = new RoundedButton("+", false);
        next.setToolTipText("다음 1분으로 이동");
        next.getAccessibleContext().setAccessibleName("다음 1분으로 이동");
        next.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) { setPlaying(false); step(STEP_MINUTES); }
        });
        buttons.add(previous);
        buttons.add(playButton);
        buttons.add(next);
        buttons.add(speedButton);
        controls.add(buttons, BorderLayout.EAST);
        return controls;
    }

    private JPanel buildViewSwitch() {
        JPanel group = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 0));
        group.setOpaque(false);
        group.add(makeViewButton("map", "건물 뷰"));
        group.add(makeViewButton("floor", "층 뷰"));
        return group;
    }

    private ViewButton makeViewButton(final String key, String text) {
        ViewButton button = new ViewButton(text);
        button.setActive(key.equals(mode));
        button.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                setMode(key);
            }
        });
        viewButtons.put(key, button);
        return button;
    }

    private JPanel buildDaySwitch() {
        JPanel group = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 0));
        group.setOpaque(false);
        for (final String day : Days.all()) {
            ViewButton button = new ViewButton(day);
            button.setActive(day.equals(currentDay));
            button.addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    setDay(day);
                }
            });
            dayButtons.put(day, button);
            group.add(button);
        }
        return group;
    }

    private JPanel buildTimelineBar() {
        DashboardCard wrap = new DashboardCard(new BorderLayout(0, 10));
        JPanel heading = new JPanel(new BorderLayout(0, 6));
        heading.setOpaque(false);
        startupNoticeLabel.setFont(Theme.sans(Font.PLAIN, 11f));
        startupNoticeLabel.setForeground(Theme.MUTED);
        heading.add(startupNoticeLabel, BorderLayout.NORTH);
        heading.add(buildPlaybackControls(), BorderLayout.CENTER);
        heading.add(buildHourSwitch(), BorderLayout.SOUTH);
        wrap.add(heading, BorderLayout.NORTH);
        peakLabel.setFont(Theme.sans(Font.PLAIN, 11f));
        peakLabel.setForeground(Theme.MUTED);
        JPanel chart = new JPanel(new BorderLayout(0, 6));
        chart.setOpaque(false);
        chart.add(peakLabel, BorderLayout.NORTH);
        timelinePanel.setPreferredSize(new Dimension(0, 76));
        chart.add(timelinePanel, BorderLayout.CENTER);
        wrap.add(chart, BorderLayout.CENTER);
        return wrap;
    }

    private JScrollPane buildHourSwitch() {
        JPanel hours = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        hours.setOpaque(false);
        hours.add(currentTimeButton);
        int firstHour = engine.getDayStartMinutes() / 60;
        int lastHour = engine.getDayEndMinutes() / 60;
        for (int hour = firstHour; hour <= lastHour; hour++) {
            final int minutes = hour * 60;
            ViewButton button = new ViewButton(hour + "시");
            boolean available = minutes >= engine.getDayStartMinutes() && minutes <= engine.getDayEndMinutes();
            button.setEnabled(available);
            button.setToolTipText(available ? Schedule.formatTime(minutes) + "으로 이동"
                    : "조회 가능 범위 " + Schedule.formatTime(engine.getDayStartMinutes()) + "~"
                            + Schedule.formatTime(engine.getDayEndMinutes()) + " 밖의 시각입니다");
            button.addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    setPlaying(false);
                    startupNoticeLabel.setVisible(false);
                    currentMinutes = minutes;
                    refresh();
                }
            });
            hourButtons.put(Integer.valueOf(hour), button);
            hours.add(button);
        }
        JScrollPane scroll = new JScrollPane(hours, JScrollPane.VERTICAL_SCROLLBAR_NEVER,
                JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Theme.PANEL);
        scroll.setPreferredSize(new Dimension(0, 48));
        return scroll;
    }

    private void wireActions() {
        currentTimeButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) { moveToCurrentTime(); }
        });
        playButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                setPlaying(!timer.isRunning());
            }
        });
        speedButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                speedIndex = (speedIndex + 1) % SPEEDS.length;
                speedButton.setText(speedText());
                timer.setDelay((int) Math.round(200.0 / SPEEDS[speedIndex]));
            }
        });
        backButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                floorPanel.setFocused(null);
                setMode(detailOrigin);
            }
        });
        floorPanel.addPropertyChangeListener("focusedBuilding", new PropertyChangeListener() {
            @Override
            public void propertyChange(PropertyChangeEvent event) {
                if (event.getOldValue() == null && event.getNewValue() != null) {
                    detailOrigin = mode;
                }
                updateBackButton();
            }
        });
        mapPanel.setBuildingListener(new CampusMapPanel.BuildingListener() {
            @Override
            public void onBuildingSelected(Building building) {
                detailOrigin = "map";
                floorPanel.setFocused(building);
                setMode("floor");
            }
        });
        timelinePanel.setSeekListener(new TimelinePanel.SeekListener() {
            @Override
            public void onSeek(int minutes) {
                setPlaying(false);
                startupNoticeLabel.setVisible(false);
                currentMinutes = minutes;
                refresh();
            }
        });
    }

    // ────────────────────────────── 동작

    private void setMode(String next) {
        mode = next;
        stageLayout.show(stage, mode);
        for (Map.Entry<String, ViewButton> entry : viewButtons.entrySet()) {
            entry.getValue().setActive(entry.getKey().equals(mode));
        }
        updateBackButton();
    }

    private void updateBackButton() {
        backButton.setText("map".equals(detailOrigin) ? "← 건물 뷰" : "← 전체 층 뷰");
        backButton.setVisible("floor".equals(mode) && floorPanel.getFocused() != null);
    }

    private void setDay(String day) {
        startupNoticeLabel.setVisible(false);
        currentDay = day;
        for (Map.Entry<String, ViewButton> entry : dayButtons.entrySet()) {
            entry.getValue().setActive(entry.getKey().equals(day));
        }
        timelinePanel.setSeries(seriesCache.get(day));
        refresh();
        requestSeries(day);
    }

    private void setPlaying(boolean playing) {
        if (playing) {
            timer.start();
        } else {
            timer.stop();
        }
        playButton.setText(playing ? "일시정지" : "재생");
    }

    private void step(int minutes) {
        startupNoticeLabel.setVisible(false);
        currentMinutes += minutes;
        if (currentMinutes > engine.getDayEndMinutes()) {
            currentMinutes = engine.getDayStartMinutes();
            setDay(Days.next(currentDay));
            return;
        }
        if (currentMinutes < engine.getDayStartMinutes()) {
            currentMinutes = engine.getDayEndMinutes();
            setDay(Days.previous(currentDay));
            return;
        }
        refresh();
    }

    private void refresh() {
        snapshot = engine.snapshotAt(currentDay, currentMinutes);

        dayLabel.setText(currentDay);
        timeLabel.setText(Schedule.formatTime(currentMinutes));
        phaseLabel.setText(snapshot.getMovingCount() > 0 ? "쉬는시간 이동"
                : (snapshot.getInClassCount() > 0 ? "수업 중" : ""));

        mapPanel.setSnapshot(snapshot);
        floorPanel.setSnapshot(snapshot);
        statsPanel.update(snapshot);
        timelinePanel.setCurrentMinutes(currentMinutes);
        for (Map.Entry<Integer, ViewButton> entry : hourButtons.entrySet()) {
            entry.getValue().setActive(entry.getKey().intValue() * 60 == currentMinutes);
        }
        updateBackButton();
    }

    /**
     * 하루 추이를 배경에서 계산한다.
     *
     * 800분이 넘는 하루를 1분 단위로 훑으면 2초 가까이 걸린다. 화면이 멈추면 안 되므로
     * 배경 스레드에서 계산하고 끝나면 타임라인에 넣는다.
     */
    private void requestSeries(final String day) {
        if (seriesCache.containsKey(day)) {
            timelinePanel.setSeries(seriesCache.get(day));
            updatePeakLabel(seriesCache.get(day));
            return;
        }
        timelinePanel.setSeries(null);
        peakLabel.setText(day + "요일 추이를 계산하는 중...");
        if (!pendingSeries.add(day)) return;

        new SwingWorker<DaySeries, Void>() {
            @Override
            protected DaySeries doInBackground() {
                return DaySeries.compute(engine, day);
            }

            @Override
            protected void done() {
                try {
                    DaySeries computed = get();
                    seriesCache.put(day, computed);
                    if (day.equals(currentDay)) {
                        timelinePanel.setSeries(computed);
                        updatePeakLabel(computed);
                    }
                } catch (Exception exception) {
                    if (day.equals(currentDay)) {
                        peakLabel.setText("추이 계산 실패: " + exception.getMessage());
                    }
                } finally {
                    pendingSeries.remove(day);
                }
            }
        }.execute();
    }

    private void updatePeakLabel(DaySeries series) {
        int index = series.getPeakMovingMinute() - series.getStartMinutes();
        peakLabel.setText(String.format(
                "면적 = 층 체류 인원(수업+수업 전후) · 선 = 이동 인원      %s요일 최대 이동 %s · %d명",
                series.getDay(), Schedule.formatTime(series.getPeakMovingMinute()),
                series.getMovingAt(index)));
    }

    private void saveResult() {
        try {
            File file = new ReportGenerator().save(new File("reports"), snapshot,
                    engine.getCampus(), engine.getCongestionAnalyzer());
            JOptionPane.showMessageDialog(this, "결과가 저장되었습니다.\n" + file.getAbsolutePath());
        } catch (Exception exception) {
            JOptionPane.showMessageDialog(this, "결과 저장 실패: " + exception.getMessage(),
                    "오류", JOptionPane.ERROR_MESSAGE);
        }
    }

    // ────────────────────────────── 버튼

    /** 선택 상태를 갖는 세그먼트 버튼. 요일과 뷰 전환에 쓴다. */
    private static class ViewButton extends JButton {
        private boolean selected;

        ViewButton(String text) {
            super(text);
            setFocusPainted(false);
            setBorderPainted(false);
            setContentAreaFilled(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(Theme.sans(Font.BOLD, 12f));
            setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
            setMargin(new Insets(6, 12, 6, 12));
        }

        void setActive(boolean value) {
            this.selected = value;
            setForeground(value ? Color.WHITE : Theme.MUTED);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (selected) {
                g.setColor(Theme.ACCENT);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
            } else if (getModel().isRollover()) {
                g.setColor(Theme.RULE_SOFT);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    private static class RoundedButton extends JButton {
        private final boolean primary;

        RoundedButton(String text, boolean primary) {
            super(text);
            this.primary = primary;
            setFocusPainted(false);
            setBorderPainted(false);
            setContentAreaFilled(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(Theme.sans(Font.BOLD, 12f));
            setForeground(primary ? Color.WHITE : Theme.INK);
            setBorder(BorderFactory.createEmptyBorder(7, 13, 7, 13));
            setMargin(new Insets(7, 13, 7, 13));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color fill = primary ? Theme.ACCENT : Theme.SUNKEN;
            if (getModel().isRollover()) {
                fill = primary ? Theme.ACCENT_DEEP : Theme.ACCENT_WASH;
            }
            g.setColor(fill);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
            if (!primary) {
                g.setColor(Theme.RULE);
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }
}
