package campusflow.gui;

import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.LayoutManager;
import java.awt.RenderingHints;
import java.awt.image.BaseMultiResolutionImage;
import java.awt.image.BufferedImage;

/** 지도 테마에 영향을 주지 않는 대시보드 카드. */
final class DashboardCard extends JPanel {
    static final Color BACKGROUND = new Color(247, 248, 253);

    DashboardCard(LayoutManager layout) {
        super(layout);
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
    }

    static JLabel label(String text, int size, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.sans(size >= 18 ? Font.BOLD : Font.PLAIN, size));
        label.setForeground(color);
        return label;
    }

    static JLabel logo(int width) {
        ImageIcon artwork = new ImageIcon("assets/campusflow-logo.png");
        if (artwork.getIconWidth() <= 0) {
            return label("CampusFlow", 24, Theme.ACCENT_DEEP);
        }
        int height = Math.round((float) width * artwork.getIconHeight() / artwork.getIconWidth());
        Image source = artwork.getImage();
        Image scaled = new BaseMultiResolutionImage(
                scaleLogo(source, width, height),
                scaleLogo(source, width * 2, height * 2));
        JLabel logo = new JLabel(new ImageIcon(scaled, "CampusFlow"), JLabel.LEFT);
        logo.getAccessibleContext().setAccessibleName("CampusFlow");
        return logo;
    }

    private static BufferedImage scaleLogo(Image source, int width, int height) {
        BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D graphics = scaled.createGraphics();
        try {
            graphics.setRenderingHint(
                    RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return scaled;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
        g.setColor(Theme.RULE);
        g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
        g.dispose();
    }
}
