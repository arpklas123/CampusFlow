package campusflow.gui;

import campusflow.model.CongestionLevel;

import java.awt.Color;
import java.awt.Font;

/**
 * 화면 전체가 공유하는 색과 서체.
 *
 * 값은 {@code docs/mockup.html} 과 같다. 목업이 구현 목표 화면이므로 색이 어긋나면
 * 두 화면을 나란히 놓고 비교할 수 없다.
 */
public final class Theme {
    public static final Color GROUND = new Color(233, 241, 249);
    public static final Color PANEL = new Color(255, 255, 255);
    public static final Color SUNKEN = new Color(245, 249, 253);
    public static final Color RULE = new Color(211, 224, 238);
    public static final Color RULE_SOFT = new Color(230, 239, 248);

    public static final Color INK = new Color(31, 41, 55);
    public static final Color MUTED = new Color(93, 108, 126);
    public static final Color FAINT = new Color(138, 154, 172);

    public static final Color ACCENT = new Color(47, 111, 237);
    public static final Color ACCENT_DEEP = new Color(29, 78, 190);
    public static final Color ACCENT_WASH = new Color(229, 238, 254);

    public static final Color LOW = new Color(72, 187, 120);
    public static final Color MEDIUM = new Color(245, 171, 66);
    public static final Color HIGH = new Color(239, 89, 82);
    public static final Color LOW_WASH = new Color(232, 247, 238);
    public static final Color MEDIUM_WASH = new Color(253, 242, 224);
    public static final Color HIGH_WASH = new Color(253, 235, 234);

    private static final String SANS = pickSans();

    private Theme() {
    }

    private static String pickSans() {
        String[] candidates = {"Pretendard", "Malgun Gothic", "맑은 고딕", "Apple SD Gothic Neo"};
        java.awt.GraphicsEnvironment environment =
                java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment();
        String[] available = environment.getAvailableFontFamilyNames();
        for (String candidate : candidates) {
            for (String name : available) {
                if (candidate.equals(name)) {
                    return candidate;
                }
            }
        }
        return Font.SANS_SERIF;
    }

    public static Font sans(int style, float size) {
        return new Font(SANS, style, (int) size).deriveFont(size);
    }

    public static Font mono(int style, float size) {
        return new Font(Font.MONOSPACED, style, (int) size).deriveFont(size);
    }

    public static Color of(CongestionLevel level) {
        if (level == CongestionLevel.HIGH) return HIGH;
        if (level == CongestionLevel.MEDIUM) return MEDIUM;
        return LOW;
    }

    /** 인원이 없는 칸. 정원 0인 층과 통행 없는 계단에 쓴다. */
    public static final Color IDLE = new Color(214, 223, 233);
}
