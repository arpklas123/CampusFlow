package campusflow.gui;

import campusflow.io.ReportGenerator;
import campusflow.io.SunmoonChat;
import campusflow.model.Building;
import campusflow.model.CampusLayout;
import campusflow.model.Days;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.Schedule;
import campusflow.simulation.DaySeries;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.SimulationSnapshot;
import campusflow.simulation.query.QueryDataContext;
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
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;

/**
 * 메인 창.
 */
public class CampusFlowFrame extends JFrame {
    /** 재생 한 번에 넘기는 캠퍼스 시간(분). */
    private static final int STEP_MINUTES = 1;

    /** 실제 안내창을 테스트에서 기록용 콜백으로 대체한다. */
    public interface TimeNotice {
        void show(String message);
    }

    private static final double[] SPEEDS = {0.5, 0.8, 1, 1.5, 2, 4, 12};

    private final SimulationEngine engine;
    private final Clock campusClock;
    private final TimeNotice timeNotice;
    private final CampusMapPanel mapPanel;
    private final FloorStackPanel floorPanel;
    private final StatsPanel statsPanel;
    private final TimelinePanel timelinePanel;
    private final JScrollPane floorScroll;
    private final CardLayout stageLayout = new CardLayout();
    private final JPanel stage = new JPanel(stageLayout);
    private final ChatHistoryPanel chatHistory;
    private final ChatHistoryPanel.QuestionField quickQuestion =
            new ChatHistoryPanel.QuestionField("캠퍼스 혼잡도에 대해 질문하세요");
    private final JButton askButton = new RoundedButton("질문 →", true);
    private final JLabel chatContext = DashboardCard.label("", 12, Theme.MUTED);
    private final JButton clearHistory = new RoundedButton("대화 기록 초기화", false);
    private final JLabel viewLegend =
            DashboardCard.label("여유 <50%   ·   보통 50~80% 미만   ·   혼잡 ≥80%", 11, Theme.MUTED);
    private final QueryPrompt queryPrompt;
    private final QueryFlow queryFlow;
    private SunmoonChat sunmoonChat;
    private SwingWorker<QueryFlow.ChatAnswer, Void> chatWorker;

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
    private final Map<Integer, ViewButton> hourButtons = new HashMap<Integer, ViewButton>();
    private final Map<String, DaySeries> seriesCache = new HashMap<String, DaySeries>();
    private final Set<String> pendingSeries = new HashSet<String>();

    private final Timer timer;
    private final Timer clockTimer;
    private final Timer minimumSizeTimer;
    private String currentDay;
    private int currentMinutes;
    private String mode = "map";
    private String lastSimulationView = "map";
    private String detailOrigin = "floor";
    private int speedIndex = 5;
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
        this.chatHistory = new ChatHistoryPanel(engine.getDayStartMinutes(), engine.getDayEndMinutes());
        this.queryPrompt = new QueryPrompt(engine.getCampus(), layout, engine.getStudents());
        this.queryFlow = new QueryFlow(new QueryValidator(engine.getCampus(), layout),
                new QueryService(engine.getCampus(), engine, engine.getCongestionAnalyzer(),
                        QueryDataContext.localCsv(), layout));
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
        cancelChatQuestion();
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
        stage.add(chatHistory, "chat");

        DashboardCard mapCard = new DashboardCard(new BorderLayout(0, 10));
        JPanel tools = new JPanel(new BorderLayout(12, 0));
        tools.setOpaque(false);
        tools.add(buildViewSwitch(), BorderLayout.WEST);
        JPanel trailing = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        trailing.setOpaque(false);
        trailing.add(viewLegend);
        chatContext.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 4));
        trailing.add(chatContext);
        trailing.add(clearHistory);
        backButton.setVisible(false);
        trailing.add(backButton);
        tools.add(trailing, BorderLayout.EAST);
        mapCard.add(tools, BorderLayout.NORTH);
        mapCard.add(stage, BorderLayout.CENTER);
        updateViewTools();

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
        main.add(analysis, BorderLayout.EAST);

        JPanel body = new JPanel(new BorderLayout(0, 16));
        body.setOpaque(false);
        body.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));
        body.add(statsPanel.getSummaryPanel(), BorderLayout.NORTH);
        body.add(main, BorderLayout.CENTER);
        body.add(buildTimelineBar(), BorderLayout.SOUTH);
        add(body, BorderLayout.CENTER);
    }

    private JPanel buildTopBar() {
        JPanel bar = new JPanel(new BorderLayout(20, 0));
        bar.setBackground(Theme.PANEL);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.RULE),
                BorderFactory.createEmptyBorder(14, 22, 14, 22)));
        JPanel brand = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 3));
        brand.setOpaque(false);
        brand.add(DashboardCard.label("CampusFlow", 24, Theme.ACCENT_DEEP));
        brand.add(DashboardCard.label("캠퍼스 혼잡도 · 시간표 기반 시뮬레이션", 11, Theme.MUTED));
        bar.add(brand, BorderLayout.WEST);
        bar.add(ChatHistoryPanel.quickAskBar(quickQuestion, askButton), BorderLayout.CENTER);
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
        ViewButton chat = makeViewButton("chat", "챗봇 기록");
        chat.setIcon(new ChatHistoryPanel.ChatIcon(chat));
        chat.setIconTextGap(6);
        group.add(chat);
        return group;
    }

    private ViewButton makeViewButton(final String key, String text) {
        ViewButton button = new ViewButton(text, true);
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
        scroll.setPreferredSize(new Dimension(0, 36));
        return scroll;
    }

    private void wireActions() {
        ActionListener ask = new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                if (quickQuestion.getText().isBlank()) {
                    setMode("chat");
                    chatHistory.focusInput();
                } else if (submitChatQuestion(quickQuestion.getText())) {
                    quickQuestion.setText("");
                }
            }
        };
        quickQuestion.addActionListener(ask);
        askButton.addActionListener(ask);
        chatHistory.setActions(new ChatHistoryPanel.Actions() {
            @Override
            public boolean ask(String question) { return submitChatQuestion(question); }

            @Override
            public void cancel() { cancelChatQuestion(); }

            @Override
            public boolean canShowBuildingOnMap(ValidatedQuery query) {
                return mapPanel.canHighlight(query.getBuilding());
            }

            @Override
            public void navigate(ValidatedQuery query, boolean map) { navigateToQuery(query, map); }
        });
        clearHistory.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                chatHistory.clear();
                updateViewTools();
                chatHistory.focusInput();
            }
        });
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
        if (!"chat".equals(next)) lastSimulationView = next;
        stageLayout.show(stage, mode);
        for (Map.Entry<String, ViewButton> entry : viewButtons.entrySet()) {
            entry.getValue().setActive(entry.getKey().equals(mode));
        }
        updateBackButton();
        updateViewTools();
    }

    private void updateBackButton() {
        backButton.setText("map".equals(detailOrigin) ? "← 건물 뷰" : "← 전체 층 뷰");
        backButton.setVisible("floor".equals(mode) && floorPanel.getFocused() != null);
    }

    private void updateViewTools() {
        boolean showingChat = "chat".equals(mode);
        viewLegend.setVisible(!showingChat);
        chatContext.setVisible(showingChat);
        clearHistory.setVisible(showingChat);
        clearHistory.setEnabled(chatWorker == null && chatHistory.getQuestionCount() > 0);
        int count = chatHistory.getQuestionCount();
        viewButtons.get("chat").setCount(count);
        chatContext.setText("시뮬레이션 기준  " + chatTime(currentDay, currentMinutes));
    }

    private boolean submitChatQuestion(String rawQuestion) {
        String question = rawQuestion.strip();
        if (chatWorker != null || question.isEmpty()) return false;
        Building building = "floor".equals(lastSimulationView) ? floorPanel.getFocused() : mapPanel.getSelectedBuilding();
        Link walk = "map".equals(lastSimulationView) ? mapPanel.getSelectedWalkLink() : null;
        final QueryScreenContext screen = new QueryScreenContext(currentDay, currentMinutes, building, null, walk);

        chatWorker = new SwingWorker<QueryFlow.ChatAnswer, Void>() {
            @Override
            protected QueryFlow.ChatAnswer doInBackground() throws IOException, InterruptedException {
                String prompt = queryPrompt.build(question);
                String condition = chatClient().complete(prompt);
                return queryFlow.answerForChat(condition, screen);
            }

            @Override
            protected void done() {
                if (chatWorker != this) return;
                chatWorker = null;
                if (!isDisplayable()) return;
                try {
                    chatHistory.showAnswer(get());
                } catch (CancellationException cancelled) {
                    chatHistory.showNotice("질문을 취소했습니다.");
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    chatHistory.showNotice("질문 처리가 중단됐습니다.");
                } catch (ExecutionException failure) {
                    chatHistory.showNotice(chatError(failure.getCause()));
                } finally {
                    quickQuestion.setEnabled(true);
                    askButton.setEnabled(true);
                    chatHistory.setPending(false);
                    updateViewTools();
                }
            }
        };
        chatHistory.addQuestion(question, chatTime(screen.getDay(), screen.getTimeMinutes()));
        chatHistory.setPending(true);
        quickQuestion.setEnabled(false);
        askButton.setEnabled(false);
        setMode("chat");
        chatWorker.execute();
        return true;
    }

    private static String chatError(Throwable cause) {
        if (cause instanceof IllegalArgumentException || cause instanceof IllegalStateException) {
            return cause.getMessage();
        }
        if (cause instanceof IOException || cause instanceof java.io.UncheckedIOException) {
            String message = cause.getMessage();
            if (message != null && message.startsWith("LLM API 요청 실패: HTTP ")) return message;
            return "LLM API 연결 또는 응답 처리에 실패했습니다. 네트워크와 API 설정을 확인해 주세요.";
        }
        return "질문 처리에 실패했습니다. 다시 시도해 주세요.";
    }

    private void cancelChatQuestion() {
        if (chatWorker != null) chatWorker.cancel(true);
    }

    /** 질문이 검증된 뒤에만 HTTP 클라이언트를 준비해 대시보드 시작을 독립시킨다. */
    private synchronized SunmoonChat chatClient() {
        if (sunmoonChat == null) sunmoonChat = new SunmoonChat(repositoryRoot());
        return sunmoonChat;
    }

    private static Path repositoryRoot() {
        Path current = Path.of("").toAbsolutePath().normalize();
        return Files.isRegularFile(current.resolve(".env.example")) ? current : current.resolve("../..").normalize();
    }

    private static String chatTime(String day, int minutes) {
        return day + "요일 " + Schedule.formatTime(minutes);
    }

    private void navigateToQuery(ValidatedQuery query, boolean map) {
        setPlaying(false);
        startupNoticeLabel.setVisible(false);
        currentMinutes = query.getTimeMinutes();
        if (!query.getDay().equals(currentDay)) setDay(query.getDay());
        else refresh();

        Link link = query.getSelectedLink();
        if (link != null && link.getType() == LinkType.WALK) {
            mapPanel.setSelectedWalkLink(link);
            setMode("map");
        } else if (map) {
            mapPanel.highlightBuilding(query.getBuilding());
            setMode("map");
        } else {
            mapPanel.setSelectedWalkLink(null);
            floorPanel.setFocused(query.getBuilding());
            detailOrigin = "map";
            setMode("floor");
        }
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
        updateViewTools();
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
        private final boolean outlined;
        private int count;
        private int badgeWidth;

        ViewButton(String text) {
            this(text, false);
        }

        ViewButton(String text, boolean outlined) {
            super(text);
            this.outlined = outlined;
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

        void setCount(int value) {
            if (count == value) return;
            count = value;
            badgeWidth = value > 0 ? Math.max(19, getFontMetrics(Theme.sans(Font.BOLD, 11))
                    .stringWidth(Integer.toString(value)) + 9) : 0;
            setBorder(BorderFactory.createEmptyBorder(6, 12, 6, badgeWidth == 0 ? 12 : badgeWidth + 18));
            getAccessibleContext().setAccessibleName(value == 0 ? getText() : getText() + " · 질문 " + value + "개");
            revalidate();
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (selected) {
                g.setColor(Theme.ACCENT);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
            } else if (outlined || getModel().isRollover()) {
                g.setColor(getModel().isRollover() ? Theme.RULE_SOFT : Theme.PANEL);
                g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
                if (outlined) {
                    g.setColor(Theme.RULE);
                    g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
                }
            }
            g.dispose();
            super.paintComponent(graphics);
            if (count > 0) {
                Graphics2D badge = (Graphics2D) graphics.create();
                badge.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                badge.setFont(Theme.sans(Font.BOLD, 11));
                String number = Integer.toString(count);
                int x = getWidth() - 10 - badgeWidth;
                int y = (getHeight() - 19) / 2;
                badge.setColor(selected ? Theme.ACCENT_DEEP : Theme.ACCENT_WASH);
                badge.fillRoundRect(x, y, badgeWidth, 19, 19, 19);
                badge.setColor(selected ? Color.WHITE : Theme.ACCENT_DEEP);
                badge.drawString(number, x + (badgeWidth - badge.getFontMetrics().stringWidth(number)) / 2,
                        y + (19 - badge.getFontMetrics().getHeight()) / 2 + badge.getFontMetrics().getAscent());
                badge.dispose();
            }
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
