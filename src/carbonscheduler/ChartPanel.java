
package carbonscheduler;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.Map;
import javax.swing.JPanel;

public class ChartPanel extends JPanel {

    private Simulator.Result res;

    private static final Color[] COLORS = {
        new Color(35, 157, 112),
        new Color(65, 145, 205),
        new Color(235, 119, 101)
    };

    private static final Color PURPLE = new Color(112, 78, 190);
    private static final Color TEXT = new Color(48, 48, 65);
    private static final Color MUTED = new Color(117, 117, 132);
    private static final Color GRID = new Color(225, 225, 232);
    private static final Color DEFAULT_COLOR = new Color(130, 130, 145);
    private static final Color CARBON_COLOR = new Color(35, 157, 112);

    public ChartPanel() {
        setOpaque(true);
        setBackground(Color.WHITE);
    }

    public void setResult(Simulator.Result result) {
        this.res = result;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g0) {

        super.paintComponent(g0);

        Graphics2D g = (Graphics2D) g0.create();

        try {

            g.setRenderingHint(
                    RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON
            );

            g.setRenderingHint(
                    RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON
            );

            int w = getWidth();
            int h = getHeight();

            g.setColor(TEXT);
            g.setFont(new Font("Segoe UI", Font.BOLD, 17));

            if (res == null) {

                g.drawString("GRID CARBON INTENSITY", 22, 28);

                g.setFont(new Font("Segoe UI", Font.PLAIN, 13));
                g.setColor(MUTED);

                g.drawString(
                        "Run a simulation to see carbon intensity and emission comparison.",
                        22,
                        52
                );

                return;
            }

            if (res.trace == null || res.trace.isEmpty()) {

                drawMessage(
                        g,
                        "No grid carbon-intensity data is available.",
                        w,
                        h
                );

                return;
            }

            if (w < 250 || h < 170) {
                return;
            }

            // -------------------------------------------------
            // 1. Layout
            // -------------------------------------------------

            int pad = 48;
            int titleY = 25;
            int plotTop = 82;
            int plotBottom = h - 48;

            boolean showComparison = w >= 620;

            int plotRight;

            if (showComparison) {
                plotRight = (int) (w * 0.57) - 18;
            } else {
                plotRight = w - 28;
            }

            plotRight = Math.max(pad + 30, plotRight);

            if (plotBottom <= plotTop + 20) {
                return;
            }

            // -------------------------------------------------
            // 2. Chart heading
            // -------------------------------------------------

            g.setColor(PURPLE);
            g.setFont(new Font("Segoe UI", Font.BOLD, 17));

            g.drawString(
                    "GRID CARBON INTENSITY",
                    pad,
                    titleY
            );

            int hoursCount = 0;

            for (double[] values : res.trace.values()) {

                if (values != null) {
                    hoursCount = Math.max(hoursCount, values.length);
                }
            }

            g.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            g.setColor(TEXT);

            g.drawString(
                    "(gCO2/kWh)  •  Next " + hoursCount + " hours",
                    pad,
                    titleY + 20
            );

            // -------------------------------------------------
            // 3. Find chart maximum
            // -------------------------------------------------

            double max = 0.0;

            for (double[] values : res.trace.values()) {

                if (values == null) {
                    continue;
                }

                for (double value : values) {

                    if (Double.isFinite(value) && value >= 0) {
                        max = Math.max(max, value);
                    }
                }
            }

            if (max <= 0.0) {
                max = 1.0;
            }

            double chartMax = max * 1.10;

            if (!Double.isFinite(chartMax)) {
                chartMax = max;
            }

            // -------------------------------------------------
            // 4. Draw axes and grid
            // -------------------------------------------------

            g.setStroke(new BasicStroke(1f));
            g.setColor(GRID);

            int chartHeight = plotBottom - plotTop;

            for (int i = 0; i <= 4; i++) {

                int y = plotBottom - i * chartHeight / 4;

                g.drawLine(pad, y, plotRight, y);

                double labelValue = chartMax * i / 4.0;

                g.setFont(new Font("Segoe UI", Font.PLAIN, 10));
                g.setColor(MUTED);

                g.drawString(
                        String.format("%.0f", labelValue),
                        8,
                        y + 4
                );

                g.setColor(GRID);
            }

            g.setColor(TEXT);

            g.drawLine(
                    pad,
                    plotTop,
                    pad,
                    plotBottom
            );

            // -------------------------------------------------
            // 5. Draw forecast lines
            // -------------------------------------------------

            int zoneIndex = 0;

            for (Map.Entry<String, double[]> entry
                    : res.trace.entrySet()) {

                double[] values = entry.getValue();

                if (values == null || values.length < 2) {
                    zoneIndex++;
                    continue;
                }

                Color zoneColor =
                        COLORS[zoneIndex % COLORS.length];

                g.setColor(zoneColor);
                g.setStroke(new BasicStroke(
                        2.5f,
                        BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND
                ));

                for (int i = 1; i < values.length; i++) {

                    double previous = values[i - 1];
                    double current = values[i];

                    if (!Double.isFinite(previous)
                            || !Double.isFinite(current)
                            || previous < 0
                            || current < 0) {
                        continue;
                    }

                    int x1 = pad + (int) (
                            (long) (i - 1) * (plotRight - pad)
                            / (values.length - 1)
                    );

                    int x2 = pad + (int) (
                            (long) i * (plotRight - pad)
                            / (values.length - 1)
                    );

                    int y1 = valueToY(
                            previous,
                            chartMax,
                            plotTop,
                            plotBottom
                    );

                    int y2 = valueToY(
                            current,
                            chartMax,
                            plotTop,
                            plotBottom
                    );

                    g.drawLine(x1, y1, x2, y2);
                }

                zoneIndex++;
            }

            // -------------------------------------------------
            // 6. Draw zone legend
            // -------------------------------------------------

            int legendX = pad;
            int legendY = plotBottom + 30;

            zoneIndex = 0;

            g.setFont(new Font("Segoe UI", Font.BOLD, 11));

            FontMetrics metrics = g.getFontMetrics();

            for (String zone : res.trace.keySet()) {

                Color zoneColor =
                        COLORS[zoneIndex % COLORS.length];

                g.setColor(zoneColor);

                g.fillOval(
                        legendX,
                        legendY - 8,
                        8,
                        8
                );

                g.setColor(TEXT);

                String label = zone;

                int availableWidth = Math.max(
                        35,
                        plotRight - legendX - 16
                );

                label = shorten(
                        label,
                        metrics,
                        availableWidth
                );

                g.drawString(
                        label,
                        legendX + 13,
                        legendY
                );

                legendX += 18 + metrics.stringWidth(label) + 18;

                if (legendX > plotRight - 35) {
                    break;
                }

                zoneIndex++;
            }

            // -------------------------------------------------
            // 7. Emission comparison
            // -------------------------------------------------

            if (showComparison) {

                drawEmissionComparison(
                        g,
                        w,
                        plotTop,
                        plotBottom
                );
            }

        } finally {
            g.dispose();
        }
    }

    private int valueToY(
            double value,
            double maximum,
            int plotTop,
            int plotBottom) {

        double ratio = value / maximum;

        ratio = Math.max(0.0, Math.min(1.0, ratio));

        return plotBottom - (int) Math.round(
                ratio * (plotBottom - plotTop)
        );
    }

    /**
     * Draws the total-emissions comparison.
     * Reduction percentage and bar values are kept
     * in a separate area above the bars.
     */
    private void drawEmissionComparison(
            Graphics2D g,
            int width,
            int plotTop,
            int plotBottom) {

        int barAreaX = (int) (width * 0.57) + 5;
        int barAreaWidth = width - barAreaX - 20;

        if (barAreaWidth < 170) {
            return;
        }

        // Heading
        g.setColor(PURPLE);
        g.setFont(new Font("Segoe UI", Font.BOLD, 17));

        g.drawString(
                "TOTAL EMISSION",
                barAreaX,
                25
        );

        g.drawString(
                "COMPARISON",
                barAreaX,
                45
        );

        double defaultValue = res.totalDefault;
        double carbonValue = res.totalCarbon;

        boolean validComparison =
                Double.isFinite(defaultValue)
                && Double.isFinite(carbonValue)
                && defaultValue >= 0
                && carbonValue >= 0;

        if (!validComparison) {

            g.setColor(MUTED);
            g.setFont(new Font("Segoe UI", Font.PLAIN, 12));

            g.drawString(
                    "Reliable comparison unavailable.",
                    barAreaX,
                    plotTop + 35
            );

            g.drawString(
                    "Check forecast data and warnings.",
                    barAreaX,
                    plotTop + 55
            );

            return;
        }

        double highest = Math.max(
                defaultValue,
                carbonValue
        );

        if (highest <= 0) {
            highest = 1.0;
        }

        int barBase = plotBottom - 5;

        // Extra space reserved above bars for text.
        int barTop = plotTop + 70;

        int availableHeight = Math.max(
                40,
                barBase - barTop
        );

        int barWidth = Math.min(
                65,
                Math.max(40, barAreaWidth / 5)
        );

        int gap = 22;

        int firstX = barAreaX + 8;
        int secondX = firstX + barWidth + gap;

        int defaultHeight = (int) Math.round(
                defaultValue / highest * availableHeight
        );

        int carbonHeight = (int) Math.round(
                carbonValue / highest * availableHeight
        );

        // -------------------------------------------------
        // Reduction percentage - separate top area
        // -------------------------------------------------

        double reduction = res.reductionPct();

        if (Double.isFinite(reduction)) {

            g.setColor(PURPLE);
            g.setFont(new Font("Segoe UI", Font.BOLD, 12));

            g.drawString(
                    String.format(
                            "Reduction: %.1f%%",
                            reduction
                    ),
                    barAreaX + 8,
                    plotTop + 20
            );
        }

        // -------------------------------------------------
        // Round-Robin baseline bar
        // -------------------------------------------------

        g.setColor(DEFAULT_COLOR);

        if (defaultHeight > 0) {

            g.fillRoundRect(
                    firstX,
                    barBase - defaultHeight,
                    barWidth,
                    defaultHeight,
                    10,
                    10
            );
        }

        // -------------------------------------------------
        // Carbon-aware bar
        // -------------------------------------------------

        g.setColor(CARBON_COLOR);

        if (carbonHeight > 0) {

            g.fillRoundRect(
                    secondX,
                    barBase - carbonHeight,
                    barWidth,
                    carbonHeight,
                    10,
                    10
            );
        }

        // -------------------------------------------------
        // Values above bars
        // -------------------------------------------------

        g.setColor(TEXT);
        g.setFont(new Font("Segoe UI", Font.BOLD, 11));

        int defaultLabelY = Math.max(
                plotTop + 48,
                barBase - defaultHeight - 7
        );

        int carbonLabelY = Math.max(
                plotTop + 48,
                barBase - carbonHeight - 7
        );

        g.drawString(
                String.format("%.1f", defaultValue),
                firstX,
                defaultLabelY
        );

        g.drawString(
                String.format("%.1f", carbonValue),
                secondX,
                carbonLabelY
        );

        // -------------------------------------------------
        // Bar labels
        // -------------------------------------------------

        g.setFont(new Font("Segoe UI", Font.BOLD, 10));

        g.drawString(
                "Round-Robin",
                firstX - 5,
                barBase + 17
        );

        g.drawString(
                "Carbon-aware",
                secondX - 7,
                barBase + 32
        );

        g.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        g.setColor(MUTED);

        g.drawString(
                "gCO2",
                barAreaX + 8,
                barBase + 48
        );
    }

    private String shorten(
            String text,
            FontMetrics metrics,
            int maxWidth) {

        if (metrics.stringWidth(text) <= maxWidth) {
            return text;
        }

        String shortened = text;

        while (!shortened.isEmpty()
                && metrics.stringWidth(shortened + "...") > maxWidth) {

            shortened = shortened.substring(
                    0,
                    shortened.length() - 1
            );
        }

        return shortened.isEmpty()
                ? "..."
                : shortened + "...";
    }

    private void drawMessage(
            Graphics2D g,
            String message,
            int width,
            int height) {

        g.setColor(TEXT);
        g.setFont(new Font("Segoe UI", Font.BOLD, 15));

        FontMetrics metrics = g.getFontMetrics();

        int x = Math.max(
                15,
                (width - metrics.stringWidth(message)) / 2
        );

        int y = Math.max(
                30,
                height / 2
        );

        g.drawString(message, x, y);
    }
}

