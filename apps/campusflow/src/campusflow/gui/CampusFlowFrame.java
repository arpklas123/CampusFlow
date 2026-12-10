package campusflow.gui;

import campusflow.io.ReportGenerator;
import campusflow.io.SunmoonChat;
import campusflow.model.Building;
import campusflow.model.CampusLayout;
import campusflow.model.Days;
import campusflow.model.Link;
import campusflow.model.LinkType;
import campusflow.model.Schedule;
import campusflow.simulation.SimulationEngine;
import campusflow.simulation.SimulationSnapshot;
import campusflow.simulation.query.QueryDataContext;
import campusflow.simulation.query.QueryFlow;
import campusflow.simulation.query.QueryPrompt;
import campusflow.simulation.query.QueryScreenContext;
import campusflow.simulation.query.QueryConversation;
import campusflow.simulation.query.QueryService;
import campusflow.simulation.query.QueryValidator;
import campusflow.simulation.query.ValidatedQuery;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.ImageIcon;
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
    static final List<String> DISPLAY_DAYS = Days.all().subList(0, Days.order(Days.SATURDAY));

    /** 실제 안내창을 테스트에서 기록용 콜백으로 대체한다. */
    public interface TimeNotice {
        void show(String message);
    }

    /** 앱 1배는 실제 1초당 시뮬레이션 1분이다. */
    private static final double[] SPEEDS = {0.5, 1, 2, 5};
    private static final double BASE_PLAYBACK_SECONDS = 60.0;

    private NotificationController notifications;
    private final SimulationEngine engine;
    private final Clock campusClock;
    private final TimeNotice timeNotice;
    private final CampusMapPanel mapPanel;
    private final FloorStackPanel floorPanel;
    private final StatsPanel statsPanel;
    private final JScrollPane floorScroll;
    private final CardLayout stageLayout = new CardLayout();
    private final JPanel stage = new JPanel(stageLayout);
    private final ChatHistoryPanel chatHistory;
    private FloatingChatPane floatingChat;
    private final QueryPrompt queryPrompt;
    private final QueryFlow queryFlow;
    private SunmoonChat sunmoonChat;
    private SwingWorker<QueryConversation.Turn, Void> chatWorker;
    private QueryConversation chatConversation = new QueryConversation();


    private final JLabel clockLabel = new JLabel();
    private final JLabel dayLabel = new JLabel();
    private final JLabel timeLabel = new JLabel();
    private final JLabel phaseLabel = new JLabel();
    private final JLabel startupNoticeLabel = new JLabel();
    private final JButton playButton;
    private final JButton speedButton;
    private final JButton backButton;
    private final JButton currentTimeButton = new RoundedButton("현재 시각으로", false);
    private final Map<String, ViewButton> dayButtons = new HashMap<String, ViewButton>();
    private final Map<String, ViewButton> viewButtons = new HashMap<String, ViewButton>();
    private final Map<Integer, ViewButton> hourButtons = new HashMap<Integer, ViewButton>();

    private final Timer timer;
    private final Timer clockTimer;
    private final Timer minimumSizeTimer;
    private String currentDay;
    private int currentMinutes;
    private double currentSeconds;
    private long lastPlaybackNanos;

    private String mode = "map";
    private String detailOrigin = "floor";
    private int speedIndex = 1;
    private SimulationSnapshot snapshot;

    public CampusFlowFrame(SimulationEngine engine, CampusLayout layout) {
        this(engine, layout, Clock.system(ZoneId.of("Asia/Seoul")));
    }

    /** 시작 시각을 고정해 GUI의 날짜·경계 동작을 검증할 수 있다. */
    public CampusFlowFrame(SimulationEngine engine, CampusLayout layout, Clock clock) {
        this(engine, layout, clock, QueryDataContext.localCsv());
    }

    public CampusFlowFrame(SimulationEngine engine, CampusLayout layout, QueryDataContext dataContext) {
        this(engine, layout, Clock.system(ZoneId.of("Asia/Seoul")), dataContext);
    }

    private CampusFlowFrame(SimulationEngine engine, CampusLayout layout, Clock clock, QueryDataContext dataContext) {
        this(engine, layout, clock, new TimeNotice() {
            @Override
            public void show(String message) {
                JOptionPane.showMessageDialog(null, message, "요일 데이터 안내", JOptionPane.INFORMATION_MESSAGE);
            }
        }, dataContext);
    }

    public CampusFlowFrame(SimulationEngine engine, CampusLayout layout, Clock clock, TimeNotice timeNotice) {
        this(engine, layout, clock, timeNotice, QueryDataContext.localCsv());
    }

    private CampusFlowFrame(SimulationEngine engine, CampusLayout layout, Clock clock, TimeNotice timeNotice,
                            QueryDataContext dataContext) {
        super("CampusFlow — 시간표 기반 캠퍼스 혼잡도 시뮬레이션");
        this.engine = engine;
        this.chatHistory = new ChatHistoryPanel(engine.getDayStartMinutes(), engine.getDayEndMinutes());
        this.queryPrompt = new QueryPrompt(engine.getCampus(), layout, engine.getStudents());
        this.queryFlow = new QueryFlow(new QueryValidator(engine.getCampus(), layout),
                new QueryService(engine.getCampus(), engine, engine.getCongestionAnalyzer(),
                        dataContext, layout));
        this.campusClock = clock.withZone(ZoneId.of("Asia/Seoul"));
        this.timeNotice = timeNotice;
        initializeTime(ZonedDateTime.now(campusClock));

        this.mapPanel = new CampusMapPanel(engine.getCampus(), layout,
                engine.getCongestionAnalyzer());
        this.floorPanel = new FloorStackPanel(engine.getCampus(), engine.getCongestionAnalyzer(), layout);
        this.statsPanel = new StatsPanel(engine.getCampus(), engine.getCongestionAnalyzer(),
                engine.getStudents().size(), layout);
        this.floorScroll = new JScrollPane(floorPanel);
        this.playButton = new RoundedButton("재생", true);
        this.speedButton = new RoundedButton(speedText(), false);
        updateSpeedDescription();
        this.backButton = new RoundedButton("← 전체 건물", false);

        this.timer = new Timer(100, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                long now = System.nanoTime();
                double elapsed = (now - lastPlaybackNanos) / 1000000000.0;
                lastPlaybackNanos = now;
                stepSeconds(elapsed * BASE_PLAYBACK_SECONDS * SPEEDS[speedIndex]);
            }
        });

        final SimpleDateFormat clockFormat = new SimpleDateFormat("HH:mm");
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
            public void windowClosing(WindowEvent event) { notificationController().requestClose(); }
            @Override
            public void windowOpened(WindowEvent event) { notificationController().start(); }
        });
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setLayout(new BorderLayout());
        getContentPane().setBackground(DashboardCard.BACKGROUND);
        buildLayout();
        wireActions();

        refresh();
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

    private void updateSpeedDescription() {
        String description = "1× = 실제 1초당 시뮬레이션 1분 · 현재 " + speedText()
                + " · 클릭하여 배속 변경";
        speedButton.setToolTipText(description);
        speedButton.getAccessibleContext().setAccessibleName("재생 배속 " + speedText());
        speedButton.getAccessibleContext().setAccessibleDescription(description);
    }

    private void initializeTime(ZonedDateTime now) {
        int day = now.getDayOfWeek().getValue();
        boolean weekend = day > DISPLAY_DAYS.size();
        if (day > Days.all().size()) {
            timeNotice.show("일요일 데이터가 없습니다.\n월요일의 현재 시각으로 대체 표시합니다.\n조회 범위 밖이면 시작 또는 종료 시각을 적용합니다.");
        }
        currentDay = weekend ? Days.MONDAY : DISPLAY_DAYS.get(day - 1);
        int requestedMinutes = now.getHour() * 60 + now.getMinute();
        currentMinutes = Math.max(engine.getDayStartMinutes(),
                Math.min(engine.getDayEndMinutes(), requestedMinutes));
        currentSeconds = engine.usesElevatorEvents() ? Math.max(engine.getDayStartMinutes() * 60.0,
                Math.min(engine.getDayEndMinutes() * 60.0, requestedMinutes * 60.0 + now.getSecond())) : currentMinutes * 60.0;
        String notice = weekend ? "주말 화면은 월요일로 대체했습니다. " : "";
        boolean outside = engine.usesElevatorEvents() ? currentSeconds != requestedMinutes * 60.0 + now.getSecond()
                : currentMinutes != requestedMinutes;
        if (outside) {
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

    private NotificationController notificationController() {
        if (notifications == null) {
            notifications = new NotificationController(this, engine, campusClock, new Runnable() {
                @Override public void run() { setPlaying(false); }
            });
        }
        return notifications;
    }

    private void stopTimers() {
        if (notifications != null) notifications.close();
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
        floorScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        floorScroll.getVerticalScrollBar().setUnitIncrement(18);
        floorScroll.getViewport().setBackground(Theme.GROUND);
        stage.add(mapPanel, "map");
        stage.add(floorScroll, "floor");

        DashboardCard mapCard = new DashboardCard(new BorderLayout(0, 10));
        JPanel tools = new JPanel(new BorderLayout(12, 0));
        tools.setOpaque(false);
        tools.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
        tools.add(centerVertically(buildViewSwitch()), BorderLayout.WEST);
        JPanel trailing = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        trailing.setOpaque(false);
        trailing.add(backButton);
        tools.add(centerVertically(trailing), BorderLayout.EAST);
        // 지도와 층 상세 사이를 오갈 때 도구줄 높이를 유지한다.
        tools.setPreferredSize(tools.getPreferredSize());
        backButton.setVisible(false);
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
        main.add(analysis, BorderLayout.EAST);

        JPanel body = new JPanel(new BorderLayout(0, 16));
        body.setOpaque(false);
        body.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));
        body.add(statsPanel.getSummaryPanel(), BorderLayout.NORTH);
        floatingChat = new FloatingChatPane(main, chatHistory, new Runnable() {
            @Override
            public void run() { chatConversation = new QueryConversation(); }
        });
        body.add(floatingChat, BorderLayout.CENTER);
        body.add(buildTimeBar(), BorderLayout.SOUTH);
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
        JLabel logo = DashboardCard.label("CampusFlow", 24, Theme.ACCENT_DEEP);
        ImageIcon artwork = new ImageIcon("assets/campusflow-logo.png");
        if (artwork.getIconWidth() > 0) {
            logo.setText(null);
            logo.setIcon(new ImageIcon(artwork.getImage().getScaledInstance(
                    144, 48, java.awt.Image.SCALE_SMOOTH), "CampusFlow"));
            logo.getAccessibleContext().setAccessibleName("CampusFlow");
        }
        brand.add(logo);
        brand.add(DashboardCard.label("캠퍼스 혼잡도 · 시간표 기반 시뮬레이션", 11, Theme.MUTED));
        bar.add(centerVertically(brand), BorderLayout.WEST);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 16, 0));
        actions.setOpaque(false);
        clockLabel.setFont(Theme.mono(Font.PLAIN, 13f));
        clockLabel.setForeground(Theme.INK);
        actions.add(clockLabel);
        JButton notificationButton = new RoundedButton("예측 알림", false);
        notificationButton.addActionListener(new ActionListener() {
            @Override public void actionPerformed(ActionEvent event) {
                Building selected = floorPanel.getFocused();
                if (selected == null) selected = mapPanel.getSelectedBuilding();
                notificationController().show(selected);
            }
        });
        actions.add(notificationButton);
        JButton save = new RoundedButton("결과 저장", true);
        save.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) { saveResult(); }
        });
        actions.add(save);
        bar.add(centerVertically(actions), BorderLayout.EAST);
        return bar;
    }

    private JPanel centerVertically(javax.swing.JComponent content) {
        JPanel slot = new JPanel(new java.awt.GridBagLayout());
        slot.setOpaque(false);
        slot.add(content);
        return slot;
    }

    private JPanel buildPlaybackControls() {
        JPanel controls = new JPanel(new BorderLayout(12, 0));
        controls.setOpaque(false);
        controls.add(centerVertically(buildDaySwitch()), BorderLayout.WEST);
        JPanel time = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
        time.setOpaque(false);
        dayLabel.setFont(Theme.sans(Font.BOLD, 14f));
        dayLabel.setForeground(Theme.ACCENT_DEEP);
        time.add(dayLabel);
        timeLabel.setFont(Theme.mono(Font.BOLD, 25f));
        timeLabel.setForeground(Theme.INK);
        time.add(timeLabel);
        phaseLabel.setFont(Theme.sans(Font.PLAIN, 11f));
        phaseLabel.setForeground(Theme.MUTED);
        time.add(phaseLabel);
        controls.add(centerVertically(time), BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        JButton previous = new RoundedButton("-", false);
        String unit = "1분으로";
        previous.setToolTipText("이전 " + unit + " 이동");
        previous.getAccessibleContext().setAccessibleName("이전 " + unit + " 이동");
        previous.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) { setPlaying(false); if (engine.usesElevatorEvents()) stepSeconds(-STEP_MINUTES * 60.0); else step(-STEP_MINUTES); }
        });
        JButton next = new RoundedButton("+", false);
        next.setToolTipText("다음 " + unit + " 이동");
        next.getAccessibleContext().setAccessibleName("다음 " + unit + " 이동");
        next.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) { setPlaying(false); if (engine.usesElevatorEvents()) stepSeconds(STEP_MINUTES * 60.0); else step(STEP_MINUTES); }
        });
        buttons.add(previous);
        buttons.add(playButton);
        buttons.add(next);
        buttons.add(speedButton);
        controls.add(centerVertically(buttons), BorderLayout.EAST);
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
        for (final String day : DISPLAY_DAYS) {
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

    private JPanel buildTimeBar() {
        DashboardCard wrap = new DashboardCard(new BorderLayout(0, 5));
        wrap.setBorder(BorderFactory.createEmptyBorder(20, 16, 16, 16));
        wrap.add(buildPlaybackControls(), BorderLayout.CENTER);
        wrap.add(buildHourSwitch(), BorderLayout.SOUTH);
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
                    currentSeconds = minutes * 60.0;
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
                updateSpeedDescription();
                lastPlaybackNanos = System.nanoTime();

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

    private void updateChatContext() {
        floatingChat.updateContext(chatTime(currentDay, currentMinutes) + " · 시뮬레이션 기준", chatWorker != null);
    }

    /** 기존 질의는 분 단위다. 화면도 같은 정각에 멈춰 현재 질의와 숫자를 일치시킨다. */
    private void alignChatTime() {
        setPlaying(false);
        if (engine.usesElevatorEvents()) {
            double aligned = Math.floor(currentSeconds / 60.0) * 60.0;
            boolean changed = aligned != currentSeconds;
            currentSeconds = aligned;
            refresh();
            if (changed) {
                startupNoticeLabel.setText("질의 시각 " + currentDay + "요일 "
                        + Schedule.formatTime(currentMinutes) + " 기준으로 화면을 맞췄습니다.");
                startupNoticeLabel.setVisible(true);
            }
        }
    }

    private boolean submitChatQuestion(String rawQuestion) {
        String question = rawQuestion.strip();
        if (chatWorker != null || question.isEmpty()) return false;
        alignChatTime();
        Building building = "floor".equals(mode) ? floorPanel.getFocused() : mapPanel.getSelectedBuilding();
        Link walk = "map".equals(mode) ? mapPanel.getSelectedWalkLink() : null;
        final QueryScreenContext screen = new QueryScreenContext(currentDay, currentMinutes,
                walk == null ? building : null, null, walk);
        final QueryConversation submittedConversation = chatConversation;

        chatWorker = new SwingWorker<QueryConversation.Turn, Void>() {
            @Override
            protected QueryConversation.Turn doInBackground() throws IOException, InterruptedException {
                return submittedConversation.answerSemantic(question, screen, queryPrompt, queryFlow, new QueryConversation.Interpreter() {
                    @Override
                    public String interpret(String prompt) throws IOException, InterruptedException {
                        return chatClient().complete(prompt);
                    }
                });
            }

            @Override
            protected void done() {
                if (chatWorker != this) return;
                chatWorker = null;
                if (!isDisplayable()) return;
                try {
                    QueryConversation.Turn turn = get();
                    chatConversation = turn.conversation();
                    chatHistory.showAnswer(turn.answer());
                } catch (CancellationException cancelled) {
                    chatHistory.showNotice("질문을 취소했습니다.");
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    chatHistory.showNotice("질문 처리가 중단됐습니다.");
                } catch (ExecutionException failure) {
                    chatHistory.showNotice(chatError(failure.getCause()));
                } finally {
                    chatHistory.setPending(false);
                    updateChatContext();
                }
            }
        };
        chatHistory.addQuestion(question, chatTime(screen.getDay(), screen.getTimeMinutes()));
        chatHistory.setPending(true);
        updateChatContext();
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
        // 초기 안내를 지워도 지도와 플로팅 패널에 배정된 높이는 유지한다.
        if (startupNoticeLabel.isVisible()) startupNoticeLabel.setText(" ");
        currentMinutes = query.getTimeMinutes();
        currentSeconds = currentMinutes * 60.0;
        updateDay(query.getDay());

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
        updateDay(day);
    }

    private void updateDay(String day) {
        currentDay = day;
        lastPlaybackNanos = System.nanoTime();

        for (Map.Entry<String, ViewButton> entry : dayButtons.entrySet()) {
            entry.getValue().setActive(entry.getKey().equals(day));
        }
        refresh();
    }

    private void setPlaying(boolean playing) {
        if (playing) {
            lastPlaybackNanos = System.nanoTime();

            timer.start();
        } else {
            timer.stop();
        }
        playButton.setText(playing ? "일시정지" : "재생");
    }

    private void step(int minutes) {
        if (engine.usesElevatorEvents()) {
            stepSeconds(minutes * 60.0);
            return;
        }
        startupNoticeLabel.setVisible(false);
        currentMinutes += minutes;
        if (currentMinutes > engine.getDayEndMinutes()) {
            currentMinutes = engine.getDayStartMinutes();
            currentSeconds = currentMinutes * 60.0;
            setDay(DISPLAY_DAYS.get((DISPLAY_DAYS.indexOf(currentDay) + 1) % DISPLAY_DAYS.size()));
            return;
        }
        if (currentMinutes < engine.getDayStartMinutes()) {
            currentMinutes = engine.getDayEndMinutes();
            currentSeconds = currentMinutes * 60.0;
            setDay(DISPLAY_DAYS.get((DISPLAY_DAYS.indexOf(currentDay) + DISPLAY_DAYS.size() - 1)
                    % DISPLAY_DAYS.size()));
            return;
        }
        currentSeconds = currentMinutes * 60.0;
        refresh();
    }

    /** 끝 정각을 한 번 표시한 뒤 요일을 넘기며 초과분은 넘겨받지 않는다. */
    private void stepSeconds(double seconds) {
        startupNoticeLabel.setVisible(false);
        double start = engine.getDayStartMinutes() * 60.0, end = engine.getDayEndMinutes() * 60.0;
        if (seconds > 0 && currentSeconds >= end) {
            currentSeconds = start;
            currentMinutes = (int) Math.floor(currentSeconds / 60);
            setDay(DISPLAY_DAYS.get((DISPLAY_DAYS.indexOf(currentDay) + 1) % DISPLAY_DAYS.size()));
        } else if (seconds < 0 && currentSeconds <= start) {
            currentSeconds = end;
            currentMinutes = (int) Math.floor(currentSeconds / 60);
            setDay(DISPLAY_DAYS.get((DISPLAY_DAYS.indexOf(currentDay) + DISPLAY_DAYS.size() - 1) % DISPLAY_DAYS.size()));
        } else {
            currentSeconds = Math.max(start, Math.min(end, currentSeconds + seconds));
            currentMinutes = (int) Math.floor(currentSeconds / 60);
            refresh();
        }
    }

    private void refresh() {
        if (engine.usesElevatorEvents()) currentMinutes = (int) Math.floor(currentSeconds / 60);
        snapshot = engine.usesElevatorEvents() ? engine.snapshotAtSeconds(currentDay, currentSeconds)
                : engine.snapshotAt(currentDay, currentMinutes);

        dayLabel.setText(currentDay);
        timeLabel.setText(Schedule.formatTime(snapshot.getTimeMinutes()));
        phaseLabel.setText(snapshot.getMovingCount() > 0 ? "쉬는시간 이동"
                : (snapshot.getInClassCount() > 0 ? "수업 중" : ""));

        mapPanel.setSnapshot(snapshot);
        floorPanel.setSnapshot(snapshot);
        statsPanel.update(snapshot);
        for (Map.Entry<Integer, ViewButton> entry : hourButtons.entrySet()) {
            entry.getValue().setActive(entry.getKey().intValue() * 60 == currentMinutes && (!engine.usesElevatorEvents() || currentSeconds == currentMinutes * 60.0));
        }
        updateBackButton();
        updateChatContext();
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
