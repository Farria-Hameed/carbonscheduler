
package carbonscheduler;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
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

            int w = getWidth();
            int h = getHeight();

            g.setColor(TEXT);
            g.setFont(new Font("Segoe UI", Font.BOLD, 17));

            if (res == null) {
                g.drawString("GRID CARBON INTENSITY", 22, 28);

                g.setFont(new Font("Segoe UI", Font.PLAIN, 13));
                g.setColor(MUTED);

                g.drawString(
                        "Run a simulation to see the carbon-intensity chart and emission comparison.",
                        22, 52
                );

                return;
            }

            if (res.trace == null || res.trace.isEmpty()) {
                g.setFont(new Font("Segoe UI", Font.BOLD, 16));
                g.drawString(
                        "No grid carbon-intensity data is available.",
                        22, 30
                );
                return;
            }

            int pad = 48;
            int titleY = 25;
            int plotTop = 66;
            int plotBottom = h - 42;
            int chartWidth = (int) (w * 0.60);
            int chartRight = chartWidth - 18;

            // Grid carbon intensity heading
            g.setColor(PURPLE);
            g.setFont(new Font("Segoe UI", Font.BOLD, 17));

            int hoursCount = res.trace.values().iterator().next().length;

            g.drawString("GRID CARBON INTENSITY", pad, titleY);

            g.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            g.setColor(TEXT);

            g.drawString(
                    "(gCO2/kWh)  •  Next " + hoursCount + " hours",
                    pad, titleY + 20
            );

            // Chart axes and scale
            double max = 0.0;

            for (double[] values : res.trace.values()) {
                for (double value : values) {
                    if (Double.isFinite(value)) {
                        max = Math.max(max, value);
                    }
                }
            }

            if (max <= 0.0) {
                max = 1.0;
            }

            g.setColor(new Color(225, 225, 232));
            g.setStroke(new BasicStroke(1f));

            g.drawLine(pad, plotBottom, chartRight, plotBottom);
            g.drawLine(pad, plotTop, pad, plotBottom);

            g.setFont(new Font("Segoe UI", Font.PLAIN, 11));
            g.setColor(MUTED);

            g.drawString(String.format("%.0f", max), 8, plotTop + 5);
            g.drawString("0", 28, plotBottom + 4);

            int zoneIndex = 0;

            for (Map.Entry<String, double[]> entry : res.trace.entrySet()) {

                double[] values = entry.getValue();

                if (values == null || values.length < 2) {
                    continue;
                }

                g.setColor(COLORS[zoneIndex % COLORS.length]);
                g.setStroke(new BasicStroke(2.5f));

                for (int i = 1; i < values.length; i++) {

                    if (!Double.isFinite(values[i - 1])
                            || !Double.isFinite(values[i])) {
                        continue;
                    }

                    int x1 = pad + (i - 1) * (chartRight - pad)
                            / (values.length - 1);

                    int x2 = pad + i * (chartRight - pad)
                            / (values.length - 1);

                    int y1 = plotBottom - (int) (values[i - 1] / max
                            * (plotBottom - plotTop));

                    int y2 = plotBottom - (int) (values[i] / max
                            * (plotBottom - plotTop));

                    g.drawLine(x1, y1, x2, y2);
                }

                g.setFont(new Font("Segoe UI", Font.BOLD, 12));

                g.drawString(
                        entry.getKey(),
                        pad + 12,
                        plotTop + 16 + zoneIndex * 17
                );

                zoneIndex++;
            }

            // Total emissions comparison heading and bars
            int barAreaX = chartWidth + 18;
            int barAreaWidth = Math.max(220, w - barAreaX - 25);
            int barBase = plotBottom;
            int barTop = plotTop + 22;

            g.setColor(PURPLE);
            g.setFont(new Font("Segoe UI", Font.BOLD, 17));

            g.drawString("TOTAL EMISSION", barAreaX, titleY);
            g.drawString("COMPARISON", barAreaX, titleY + 20);

            double defaultValue = Math.max(0.0, res.totalDefault);
            double carbonValue = Math.max(0.0, res.totalCarbon);

            double highest = Math.max(defaultValue, carbonValue);

            if (highest <= 0.0) {
                highest = 1.0;
            }

            int barWidth = Math.min(
                    70,
                    Math.max(48, barAreaWidth / 4)
            );

            int gap = 24;
            int firstX = barAreaX + 10;
            int secondX = firstX + barWidth + gap;

            int availableHeight = Math.max(60, barBase - barTop);

            int defaultHeight = (int) (
                    defaultValue / highest * availableHeight
            );

            int carbonHeight = (int) (
                    carbonValue / highest * availableHeight
            );

            g.setColor(new Color(130, 130, 145));

            g.fillRoundRect(
                    firstX,
                    barBase - defaultHeight,
                    barWidth,
                    defaultHeight,
                    10,
                    10
            );

            g.setColor(new Color(35, 157, 112));

            g.fillRoundRect(
                    secondX,
                    barBase - carbonHeight,
                    barWidth,
                    carbonHeight,
                    10,
                    10
            );

            g.setFont(new Font("Segoe UI", Font.BOLD, 12));
            g.setColor(TEXT);

            g.drawString(
                    String.format("%.1f", defaultValue),
                    firstX - 2,
                    Math.max(barTop + 12, barBase - defaultHeight - 7)
            );

            g.drawString(
                    String.format("%.1f", carbonValue),
                    secondX - 2,
                    Math.max(barTop + 12, barBase - carbonHeight - 7)
            );

            g.setFont(new Font("Segoe UI", Font.BOLD, 11));

            g.drawString("Round-Robin", firstX - 8, barBase + 17);
            g.drawString("Carbon-aware", secondX - 10, barBase + 17);

            g.setFont(new Font("Segoe UI", Font.PLAIN, 11));
            g.setColor(MUTED);

            g.drawString("gCO2", barAreaX + 10, barBase + 34);

        } finally {
            g.dispose();
        }
    }
}
