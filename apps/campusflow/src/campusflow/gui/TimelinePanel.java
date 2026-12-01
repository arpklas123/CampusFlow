package campusflow.gui;

import campusflow.model.Schedule;
import campusflow.simulation.DaySeries;

import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.awt.geom.GeneralPath;

/**
 * 하루 인원 추이 스크러버.
 *
 * 면적은 캠퍼스 내 인원(수업 + 대기), 선은 이동 인원이다. 이동은 쉬는시간마다
 * 순간적으로 솟는 모양이라 면적과 겹쳐 그려도 잘 구분된다.
 *
 * 수업과 이동을 별도 화면으로 나누지 않는다. 같은 순간에 어떤 학생은 강의실에 있고
 * 어떤 학생은 계단에 있다 — 두 상태가 번갈아 오는 것이 아니라 공존한다.
 */
public class TimelinePanel extends JPanel {
    /** 시각 이동 요청을 프레임에 알린다. */
    public interface SeekListener {
        void onSeek(int minutes);
    }

    private static final int HEIGHT = 60;
    private static final int AXIS_HEIGHT = 13;

    private DaySeries series;
    private double currentMinutes;
    private boolean secondsVisible;
    private double cursorSeconds;
    private SeekListener seekListener;

    public TimelinePanel() {
        setPreferredSize(new Dimension(0, HEIGHT));
        setBackground(Theme.SUNKEN);
        setOpaque(true);
        setToolTipText("클릭하거나 드래그해서 시각을 옮깁니다");

        MouseAdapter click = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                seek(event.getX());
            }
        };
        addMouseListener(click);
        addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseDragged(MouseEvent event) {
                seek(event.getX());
            }
        });
    }

    public void setSeekListener(SeekListener listener) {
        this.seekListener = listener;
    }

    public void setSeries(DaySeries series) {
        this.series = series;
        repaint();
    }

    public void setCurrentMinutes(int minutes) {
        this.currentMinutes = minutes;
        cursorSeconds = minutes * 60.0;
        secondsVisible = false;
        repaint();
    }

    public void setCurrentSeconds(double seconds) {
        currentMinutes = seconds / 60.0;
        cursorSeconds = seconds;
        secondsVisible = true;
        repaint();
    }

    private void seek(int x) {
        if (series == null || seekListener == null || getWidth() <= 0) return;
        double ratio = Math.max(0.0, Math.min(1.0, (double) x / getWidth()));
        int minutes = series.getStartMinutes() + (int) Math.round(ratio * (series.size() - 1));
        seekListener.onSeek(minutes);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        int width = getWidth();
        int plotHeight = getHeight() - AXIS_HEIGHT;

        if (series == null) {
            g.setColor(Theme.FAINT);
            g.setFont(Theme.sans(Font.PLAIN, 12f));
            g.drawString("하루 추이를 계산하는 중...", 12, getHeight() / 2 + 4);
            g.dispose();
            return;
        }

        drawHourGrid(g, width, plotHeight);
        drawOnCampusArea(g, width, plotHeight);
        drawMovingLine(g, width, plotHeight);
        drawCursor(g, width, plotHeight);

        g.dispose();
    }

    private double xOf(double index, int width) {
        return series.size() <= 1 ? 0 : (double) index / (series.size() - 1) * width;
    }

    private void drawHourGrid(Graphics2D g, int width, int plotHeight) {
        g.setFont(Theme.mono(Font.PLAIN, 9f));
        int first = (series.getStartMinutes() / 60 + 1) * 60;
        int last = series.getStartMinutes() + series.size() - 1;
        for (int minutes = first; minutes <= last; minutes += 60) {
            int x = (int) Math.round(xOf(minutes - series.getStartMinutes(), width));
            g.setColor(Theme.RULE_SOFT);
            g.drawLine(x, 0, x, plotHeight);
            g.setColor(Theme.FAINT);
            g.drawString(String.format("%02d", minutes / 60), x + 3, plotHeight + 10);
        }
    }

    private void drawOnCampusArea(Graphics2D g, int width, int plotHeight) {
        GeneralPath area = new GeneralPath();
        area.moveTo(0, plotHeight);
        for (int i = 0; i < series.size(); i++) {
            int value = series.getInClassAt(i) + series.getWaitingAt(i);
            double y = plotHeight - (double) value / series.getMaxOnCampus() * (plotHeight - 4);
            area.lineTo(xOf(i, width), y);
        }
        area.lineTo(width, plotHeight);
        area.closePath();
        g.setColor(Theme.RULE);
        g.fill(area);
    }

    private void drawMovingLine(Graphics2D g, int width, int plotHeight) {
        if (series.getMaxMoving() <= 0) return;
        GeneralPath line = new GeneralPath();
        for (int i = 0; i < series.size(); i++) {
            double y = plotHeight
                    - (double) series.getMovingAt(i) / series.getMaxMoving() * (plotHeight - 4);
            double x = xOf(i, width);
            if (i == 0) line.moveTo(x, y);
            else line.lineTo(x, y);
        }
        g.setColor(Theme.ACCENT);
        g.setStroke(new BasicStroke(1.5f));
        g.draw(line);
    }

    private void drawCursor(Graphics2D g, int width, int plotHeight) {
        double index = currentMinutes - series.getStartMinutes();
        if (index < 0 || index >= series.size()) return;
        int x = (int) Math.round(xOf(index, width));

        g.setColor(Theme.ACCENT);
        g.setStroke(new BasicStroke(2f));
        g.drawLine(x, 0, x, plotHeight);

        String label = Schedule.formatTime((int) Math.floor(currentMinutes))
                + (secondsVisible ? String.format(java.util.Locale.ROOT, ":%02d", (long) Math.floor(cursorSeconds) % 60) : "");
        g.setFont(Theme.mono(Font.BOLD, 10f));
        int textWidth = g.getFontMetrics().stringWidth(label);
        int boxX = Math.max(0, Math.min(width - textWidth - 10, x - textWidth / 2 - 5));
        g.setColor(Theme.ACCENT);
        g.fillRoundRect(boxX, 2, textWidth + 10, 14, 7, 7);
        g.setColor(Color.WHITE);
        g.drawString(label, boxX + 5, 13);
    }
}
