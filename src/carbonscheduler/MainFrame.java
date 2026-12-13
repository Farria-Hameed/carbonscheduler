
package carbonscheduler;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ScrollPaneConstants;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;

public class MainFrame extends JFrame {

    // Colour palette
    private static final Color BACKGROUND =
            new Color(255, 235, 220);

    private static final Color CARD = Color.WHITE;
    private static final Color PURPLE = new Color(112, 78, 190);
    private static final Color PURPLE_DARK = new Color(88, 57, 158);
    private static final Color GREEN = new Color(35, 157, 112);
    private static final Color BLUE = new Color(65, 145, 205);
    private static final Color CORAL = new Color(235, 119, 101);
    private static final Color TEXT = new Color(48, 48, 65);
    private static final Color MUTED = new Color(117, 117, 132);
    private static final Color BORDER = new Color(232, 226, 216);
    private static final Color TABLE_ALT = new Color(247, 249, 253);

    private final JComboBox<String> source =
            new JComboBox<>(new String[]{
                "Synthetic (offline)",
                "Electricity Maps (live)",
                "WattTime (live)"
            });

    private final JTextField baseUrl =
            new JTextField("https://api.electricitymaps.com/v3", 24);

    private final JLabel keyLabel = new JLabel("API key:");
    private final JPasswordField key = new JPasswordField(18);

    private final JLabel passLabel = new JLabel("Password:");
    private final JPasswordField pass = new JPasswordField(12);

    private final JTextField zones = new JTextField("DE,FR,PL", 18);

    private final JSpinner hours =
            new JSpinner(new SpinnerNumberModel(24, 12, 72, 6));

    private final JSpinner jobs =
            new JSpinner(new SpinnerNumberModel(60, 5, 1000, 5));

    private final JSpinner nodesPerZone =
            new JSpinner(new SpinnerNumberModel(3, 1, 20, 1));

    private final JSpinner maxFlex =
            new JSpinner(new SpinnerNumberModel(12, 0, 48, 1));

    private final JSpinner seed =
            new JSpinner(new SpinnerNumberModel(42, 0, 99999, 1));

    private final JLabel summary =
            new JLabel("Choose a data source and press Run.");

    private final ChartPanel chart = new ChartPanel();

    private final JButton run =
            new JButton("▶  Fetch Data & Run");

    private final DefaultTableModel model =
            new DefaultTableModel(
                    new String[]{
                        "Job",
                        "Arrive (h)",
                        "Flex (h)",
                        "Run (h)",
                        "Round-Robin node",
                        "Round-Robin gCO2",
                        "Carbon-aware node",
                        "Start (h)",
                        "Carbon-aware gCO2",
                        "Saved %",
                        "Reason"
                    },
                    0
            ) {
                @Override
                public boolean isCellEditable(int row, int column) {
                    return false;
                }
            };

    private record RunConfig(
            int sourceIndex,
            String sourceName,
            String baseUrl,
            String username,
            String password,
            List<String> zones,
            int hours,
            int jobs,
            int nodesPerZone,
            int maxFlex,
            long seed) {
    }

    public MainFrame() {

        super("Carbon-Aware Scheduler | Smart Energy Simulator");

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        styleTextField(baseUrl);
        styleTextField(zones);
        stylePasswordField(key);
        stylePasswordField(pass);

        styleSpinner(hours);
        styleSpinner(jobs);
        styleSpinner(nodesPerZone);
        styleSpinner(maxFlex);
        styleSpinner(seed);

        styleComboBox(source);
        styleButton(run);

        JPanel mainPanel = new JPanel(new BorderLayout(10, 10));
        mainPanel.setBackground(BACKGROUND);
        mainPanel.setBorder(
                BorderFactory.createEmptyBorder(10, 12, 10, 12)
        );

        JPanel topContainer = new JPanel(new BorderLayout(0, 10));
        topContainer.setBackground(BACKGROUND);

        topContainer.add(createHeader(), BorderLayout.NORTH);
        topContainer.add(createSettingsPanel(), BorderLayout.CENTER);

        mainPanel.add(topContainer, BorderLayout.NORTH);

        source.addActionListener(e -> updateFields());
        run.addActionListener(e -> start());

        updateFields();

        // Chart
        chart.setPreferredSize(new Dimension(1300, 300));
        chart.setBackground(CARD);
        chart.setBorder(
                BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(BORDER),
                        BorderFactory.createEmptyBorder(7, 7, 7, 7)
                )
        );

        // Results table
        JTable table = new JTable(model) {
            @Override
            public String getToolTipText(MouseEvent event) {

                int row = rowAtPoint(event.getPoint());
                int column = columnAtPoint(event.getPoint());

                if (row >= 0 && column >= 0) {
                    Object value = getValueAt(row, column);

                    if (value != null) {
                        return "<html><div style='width:400px;'>"
                                + escapeHtml(value.toString())
                                + "</div></html>";
                    }
                }

                return null;
            }
        };

        styleTable(table);

        JScrollPane tableScroll = new JScrollPane(
                table,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_ALWAYS,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_ALWAYS
        );

        tableScroll.setBorder(BorderFactory.createLineBorder(BORDER));
        tableScroll.getViewport().setBackground(CARD);
        tableScroll.getHorizontalScrollBar().setUnitIncrement(18);
        tableScroll.getVerticalScrollBar().setUnitIncrement(18);

        // Chart and table
        JSplitPane split = new JSplitPane(
                JSplitPane.VERTICAL_SPLIT,
                chart,
                tableScroll
        );

        split.setResizeWeight(0.55);
        split.setDividerSize(8);
        split.setBorder(BorderFactory.createEmptyBorder());
        split.setBackground(BACKGROUND);
        split.setPreferredSize(new Dimension(1300, 520));

        mainPanel.add(split, BorderLayout.CENTER);

        // Total carbon emission section
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(CARD);
        footer.setBorder(
                BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(BORDER),
                        BorderFactory.createEmptyBorder(11, 14, 11, 14)
                )
        );

        JLabel emissionTitle =
                new JLabel("TOTAL CARBON EMISSION");

        emissionTitle.setFont(
                new Font("Segoe UI", Font.BOLD, 20)
        );
        emissionTitle.setForeground(PURPLE);

        summary.setFont(
                new Font("Segoe UI", Font.BOLD, 14)
        );
        summary.setForeground(TEXT);

        JPanel footerContent = new JPanel(new GridLayout(2, 1, 0, 6));
        footerContent.setBackground(CARD);

        footerContent.add(emissionTitle);
        footerContent.add(summary);

        footer.add(footerContent, BorderLayout.CENTER);

        mainPanel.add(footer, BorderLayout.SOUTH);

        // Main content size
        mainPanel.setPreferredSize(new Dimension(1400, 1000));

        // Main horizontal and vertical scrolling
        JScrollPane mainScroll = new JScrollPane(
                mainPanel,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_ALWAYS,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_ALWAYS
        );

        mainScroll.getViewport().setBackground(BACKGROUND);
        mainScroll.getVerticalScrollBar().setUnitIncrement(18);
        mainScroll.getHorizontalScrollBar().setUnitIncrement(18);

        add(mainScroll, BorderLayout.CENTER);

        setMinimumSize(new Dimension(900, 600));
        setSize(1250, 760);
        setLocationRelativeTo(null);
    }

    private JPanel createHeader() {

        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(BACKGROUND);
        header.setBorder(
                BorderFactory.createEmptyBorder(3, 4, 4, 4)
        );

        JPanel titlePanel = new JPanel(new GridLayout(2, 1, 0, 3));
        titlePanel.setOpaque(false);

        JLabel title = new JLabel("Carbon-Aware Scheduler");
        title.setFont(new Font("Segoe UI", Font.BOLD, 30));
        title.setForeground(PURPLE);

        JLabel subtitle = new JLabel(
                "Intelligent workload scheduling for cleaner energy usage"
        );
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        subtitle.setForeground(MUTED);

        titlePanel.add(title);
        titlePanel.add(subtitle);

        JLabel tag = new JLabel("SMART ENERGY  •  LIVE SIMULATION");
        tag.setFont(new Font("Segoe UI", Font.BOLD, 13));
        tag.setForeground(GREEN);

        header.add(titlePanel, BorderLayout.WEST);
        header.add(tag, BorderLayout.EAST);

        return header;
    }

    private JPanel createSettingsPanel() {

        JPanel settings = new JPanel(new GridLayout(1, 2, 12, 0));
        settings.setBackground(BACKGROUND);

        settings.add(createSourceCard());
        settings.add(createSimulationCard());

        return settings;
    }

    private JPanel createSourceCard() {

        JPanel card = createCard();

        card.add(
                createCardTitle("01  DATA SOURCE", BLUE),
                BorderLayout.NORTH
        );

        JPanel fields = new JPanel(new GridLayout(0, 2, 8, 8));
        fields.setBackground(CARD);
        fields.setBorder(
                BorderFactory.createEmptyBorder(10, 2, 8, 2)
        );

        addField(fields, "Source", source);
        addField(fields, "Base URL", baseUrl);
        addField(fields, keyLabel, key);
        addField(fields, passLabel, pass);
        addField(fields, "Zones / regions", zones);
        addField(fields, "Forecast hours", hours);

        card.add(fields, BorderLayout.CENTER);

        return card;
    }

    private JPanel createSimulationCard() {

        JPanel card = createCard();

        card.add(
                createCardTitle("02  SIMULATION SETTINGS", PURPLE),
                BorderLayout.NORTH
        );

        JPanel fields = new JPanel(new GridLayout(0, 2, 8, 8));
        fields.setBackground(CARD);
        fields.setBorder(
                BorderFactory.createEmptyBorder(10, 2, 8, 2)
        );

        addField(fields, "Number of jobs", jobs);
        addField(fields, "Nodes per zone", nodesPerZone);
        addField(fields, "Maximum flexibility (h)", maxFlex);
        addField(fields, "Random seed", seed);

        JPanel runPanel = new JPanel(
                new FlowLayout(FlowLayout.RIGHT, 0, 3)
        );
        runPanel.setBackground(CARD);
        runPanel.add(run);

        card.add(fields, BorderLayout.CENTER);
        card.add(runPanel, BorderLayout.SOUTH);

        return card;
    }

    private JPanel createCard() {

        JPanel card = new JPanel(new BorderLayout(7, 3));
        card.setBackground(CARD);

        card.setBorder(
                BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(BORDER, 1),
                        BorderFactory.createEmptyBorder(10, 12, 9, 12)
                )
        );

        return card;
    }

    private JLabel createCardTitle(String text, Color color) {

        JLabel label = new JLabel(text);
        label.setFont(new Font("Segoe UI", Font.BOLD, 18));
        label.setForeground(color);

        return label;
    }

    private void addField(
            JPanel panel,
            String labelText,
            java.awt.Component component) {

        JLabel label = new JLabel(labelText);
        styleLabel(label);

        panel.add(label);
        panel.add(component);
    }

    private void addField(
            JPanel panel,
            JLabel label,
            java.awt.Component component) {

        styleLabel(label);

        panel.add(label);
        panel.add(component);
    }

    private void styleLabel(JLabel label) {

        label.setFont(new Font("Segoe UI", Font.BOLD, 13));
        label.setForeground(TEXT);
    }

    private void styleTextField(JTextField field) {

        field.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        field.setForeground(TEXT);
        field.setBackground(Color.WHITE);
        field.setCaretColor(PURPLE);
        field.setPreferredSize(
                new Dimension(field.getPreferredSize().width, 34)
        );

        field.setBorder(
                BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(BORDER),
                        BorderFactory.createEmptyBorder(6, 8, 6, 8)
                )
        );
    }

    private void stylePasswordField(JPasswordField field) {
        styleTextField(field);
    }

    private void styleSpinner(JSpinner spinner) {

        spinner.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        spinner.setBorder(BorderFactory.createLineBorder(BORDER));
        spinner.setBackground(Color.WHITE);
        spinner.setPreferredSize(
                new Dimension(spinner.getPreferredSize().width, 34)
        );

        JSpinner.DefaultEditor editor =
                (JSpinner.DefaultEditor) spinner.getEditor();

        styleTextField(editor.getTextField());
    }

    private void styleComboBox(JComboBox<String> combo) {

        combo.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        combo.setBackground(Color.WHITE);
        combo.setForeground(TEXT);
        combo.setPreferredSize(
                new Dimension(combo.getPreferredSize().width, 34)
        );
        combo.setBorder(BorderFactory.createLineBorder(BORDER));
    }

    private void styleButton(JButton button) {

        button.setFont(new Font("Segoe UI", Font.BOLD, 14));
        button.setForeground(Color.WHITE);
        button.setBackground(PURPLE);
        button.setFocusPainted(false);
        button.setOpaque(true);

        button.setBorder(
                BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(PURPLE_DARK),
                        BorderFactory.createEmptyBorder(9, 16, 9, 16)
                )
        );

        button.setCursor(
                new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR)
        );

        button.addMouseListener(new java.awt.event.MouseAdapter() {

            @Override
            public void mouseEntered(java.awt.event.MouseEvent e) {
                if (button.isEnabled()) {
                    button.setBackground(PURPLE_DARK);
                }
            }

            @Override
            public void mouseExited(java.awt.event.MouseEvent e) {
                if (button.isEnabled()) {
                    button.setBackground(PURPLE);
                }
            }
        });
    }

    private void styleTable(JTable table) {

        table.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        table.setForeground(TEXT);
        table.setBackground(Color.WHITE);
        table.setRowHeight(34);
        table.setShowVerticalLines(false);
        table.setShowHorizontalLines(true);
        table.setGridColor(new Color(237, 237, 243));
        table.setSelectionBackground(new Color(232, 224, 250));
        table.setSelectionForeground(TEXT);
        table.setFillsViewportHeight(true);
        table.setAutoCreateRowSorter(true);

        // Allow horizontal scrolling instead of shrinking columns
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);

        JTableHeader header = table.getTableHeader();
        header.setFont(new Font("Segoe UI", Font.BOLD, 14));
        header.setBackground(new Color(239, 233, 250));
        header.setForeground(PURPLE_DARK);
        header.setPreferredSize(new Dimension(0, 38));
        header.setReorderingAllowed(false);

        DefaultTableCellRenderer renderer =
                new DefaultTableCellRenderer() {

            @Override
            public java.awt.Component getTableCellRendererComponent(
                    JTable table,
                    Object value,
                    boolean isSelected,
                    boolean hasFocus,
                    int row,
                    int column) {

                java.awt.Component component =
                        super.getTableCellRendererComponent(
                                table,
                                value,
                                isSelected,
                                hasFocus,
                                row,
                                column
                        );

                if (!isSelected) {
                    component.setBackground(
                            row % 2 == 0 ? Color.WHITE : TABLE_ALT
                    );
                }

                component.setForeground(TEXT);
                setFont(new Font("Segoe UI", Font.PLAIN, 13));
                setBorder(
                        BorderFactory.createEmptyBorder(4, 7, 4, 7)
                );

                return component;
            }
        };

        for (int i = 0; i < table.getColumnCount(); i++) {
            table.getColumnModel()
                    .getColumn(i)
                    .setCellRenderer(renderer);
        }

        // Compact column sizes
        int[] columnWidths = {
            70, 90, 85, 85, 155, 145,
            165, 90, 165, 90, 400
        };

        for (int i = 0; i < columnWidths.length; i++) {
            table.getColumnModel()
                    .getColumn(i)
                    .setPreferredWidth(columnWidths[i]);
        }

        // Reason column with wrapped text
        table.getColumnModel()
                .getColumn(10)
                .setCellRenderer(new DefaultTableCellRenderer() {

            private final JTextArea textArea = new JTextArea();

            {
                textArea.setLineWrap(true);
                textArea.setWrapStyleWord(true);
                textArea.setFont(new Font("Segoe UI", Font.PLAIN, 13));
                textArea.setForeground(TEXT);
                textArea.setOpaque(true);
                textArea.setBorder(
                        BorderFactory.createEmptyBorder(5, 7, 5, 7)
                );
            }

            @Override
            public java.awt.Component getTableCellRendererComponent(
                    JTable table,
                    Object value,
                    boolean isSelected,
                    boolean hasFocus,
                    int row,
                    int column) {

                textArea.setText(value == null ? "" : value.toString());

                if (isSelected) {
                    textArea.setBackground(
                            table.getSelectionBackground()
                    );
                } else {
                    textArea.setBackground(
                            row % 2 == 0 ? Color.WHITE : TABLE_ALT
                    );
                }

                return textArea;
            }
        });
    }

    private void updateReasonRowHeights(JTable table) {

        int reasonColumn = 10;
        int columnWidth = table.getColumnModel()
                .getColumn(reasonColumn)
                .getWidth();

        JTextArea textArea = new JTextArea();
        textArea.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        textArea.setLineWrap(true);
        textArea.setWrapStyleWord(true);

        for (int row = 0; row < table.getRowCount(); row++) {

            Object value = table.getValueAt(row, reasonColumn);

            textArea.setText(value == null ? "" : value.toString());
            textArea.setSize(columnWidth - 14, Short.MAX_VALUE);

            int preferredHeight =
                    textArea.getPreferredSize().height + 12;

            table.setRowHeight(
                    row,
                    Math.max(34, preferredHeight)
            );
        }
    }

    private void updateFields() {

        int selected = source.getSelectedIndex();

        boolean live = selected > 0;
        boolean wattTime = selected == 2;

        baseUrl.setEnabled(selected == 1);
        key.setEnabled(live);

        keyLabel.setText(
                wattTime ? "Username:" : "API key:"
        );

        pass.setEnabled(wattTime);
        passLabel.setEnabled(wattTime);

        if (selected == 1) {

            zones.setText("DE,FR,PL");

            String environmentToken =
                    System.getenv("ELECTRICITYMAPS_TOKEN");

            if (key.getPassword().length == 0
                    && environmentToken != null
                    && !environmentToken.isBlank()) {

                key.setText(environmentToken);
            }

        } else if (selected == 2) {

            zones.setText("CAISO_NORTH");
        }

        updateControlAppearance();
    }

    private void updateControlAppearance() {

        Color disabledBackground = new Color(244, 244, 244);

        baseUrl.setBackground(
                baseUrl.isEnabled() ? Color.WHITE : disabledBackground
        );

        key.setBackground(
                key.isEnabled() ? Color.WHITE : disabledBackground
        );

        pass.setBackground(
                pass.isEnabled() ? Color.WHITE : disabledBackground
        );

        zones.setBackground(
                zones.isEnabled() ? Color.WHITE : disabledBackground
        );

        hours.setBackground(
                hours.isEnabled() ? Color.WHITE : disabledBackground
        );

        keyLabel.setForeground(key.isEnabled() ? TEXT : MUTED);
        passLabel.setForeground(pass.isEnabled() ? TEXT : MUTED);
    }

    private RunConfig captureConfig() {

        int selected = source.getSelectedIndex();

        char[] keyChars = key.getPassword();
        char[] passChars = pass.getPassword();

        String usernameOrKey;
        String password;

        try {

            usernameOrKey = new String(keyChars);
            password = new String(passChars);

        } finally {

            Arrays.fill(keyChars, '\0');
            Arrays.fill(passChars, '\0');
        }

        Set<String> uniqueZones = new LinkedHashSet<>();

        if (selected > 0) {

            for (String zone : zones.getText().split(",")) {

                String cleaned = zone.trim();

                if (!cleaned.isEmpty()) {
                    uniqueZones.add(cleaned);
                }
            }

            if (uniqueZones.isEmpty()) {

                throw new IllegalArgumentException(
                        "Enter at least one zone or region."
                );
            }
        }

        return new RunConfig(
                selected,
                String.valueOf(source.getSelectedItem()),
                baseUrl.getText().trim(),
                usernameOrKey.trim(),
                password,
                List.copyOf(uniqueZones),
                (int) hours.getValue(),
                (int) jobs.getValue(),
                (int) nodesPerZone.getValue(),
                (int) maxFlex.getValue(),
                ((Number) seed.getValue()).longValue()
        );
    }

    private Map<String, double[]> loadTrace(
            RunConfig config,
            List<String> warnings) throws Exception {

        if (config.sourceIndex() == 0) {

            return Simulator.syntheticTrace(
                    config.hours(),
                    config.seed()
            );
        }

        CarbonProvider provider;

        if (config.sourceIndex() == 1) {

            provider = new ElectricityMapsProvider(
                    config.username(),
                    config.baseUrl()
            );

        } else {

            provider = new WattTimeProvider(
                    config.username(),
                    config.password()
            );
        }

        Map<String, double[]> trace = new LinkedHashMap<>();

        for (String zone : config.zones()) {

            try {

                double[] forecast = provider.hourlyForecast(
                        zone,
                        config.hours()
                );

                validateForecast(
                        zone,
                        forecast,
                        config.hours()
                );

                trace.put(zone, forecast.clone());

            } catch (Exception ex) {

                warnings.add(
                        "Zone " + zone
                        + " excluded: " + safeMessage(ex)
                );
            }
        }

        if (trace.isEmpty()) {

            throw new IllegalStateException(
                    "No zones returned a complete valid forecast. "
                    + "Check the API credentials, regions and forecast data."
            );
        }

        return trace;
    }

    private void validateForecast(
            String zone,
            double[] forecast,
            int expectedHours) {

        if (forecast == null || forecast.length != expectedHours) {

            throw new IllegalArgumentException(
                    "Forecast length is incorrect for zone " + zone
            );
        }

        for (int i = 0; i < forecast.length; i++) {

            if (!Double.isFinite(forecast[i]) || forecast[i] < 0) {

                throw new IllegalArgumentException(
                        "Forecast is incomplete or invalid at hour "
                        + i + " for zone " + zone
                );
            }
        }
    }

    private void start() {

        final RunConfig config;

        try {

            config = captureConfig();

        } catch (Exception ex) {

            showError("Invalid settings", ex);
            return;
        }

        run.setEnabled(false);
        run.setText("⏳  Running...");
        summary.setForeground(BLUE);
        summary.setText("Fetching data and running simulation...");

        model.setRowCount(0);
        chart.setResult(null);

        new SwingWorker<Simulator.Result, Void>() {

            @Override
            protected Simulator.Result doInBackground()
                    throws Exception {

                List<String> warnings = new ArrayList<>();

                Map<String, double[]> trace = loadTrace(
                        config,
                        warnings
                );

                Simulator.Result result = Simulator.run(
                        trace,
                        config.jobs(),
                        config.nodesPerZone(),
                        config.maxFlex(),
                        config.seed()
                );

                result.warnings.addAll(0, warnings);

                return result;
            }

            @Override
            protected void done() {

                run.setEnabled(true);
                run.setText("▶  Fetch Data & Run");
                run.setBackground(PURPLE);

                try {

                    Simulator.Result result = get();

                    showResult(result, config.sourceName());

                } catch (InterruptedException ex) {

                    Thread.currentThread().interrupt();

                    summary.setForeground(CORAL);
                    summary.setText("Simulation interrupted.");

                } catch (ExecutionException ex) {

                    Throwable cause = ex.getCause() != null
                            ? ex.getCause()
                            : ex;

                    showError("Simulation error", cause);
                }
            }

        }.execute();
    }

    private void showResult(
            Simulator.Result result,
            String sourceName) {

        model.setRowCount(0);

        for (Simulator.Row row : result.rows) {

            double saved = Double.NaN;

            if (Double.isFinite(row.defE())
                    && Double.isFinite(row.carE())
                    && row.defE() > 0) {

                saved = (
                        (row.defE() - row.carE())
                        / row.defE()
                ) * 100.0;
            }

            model.addRow(new Object[]{
                row.job().id(),
                row.job().arrive(),
                row.job().flexHours(),
                row.job().runHours(),
                row.defNode(),
                formatValue(row.defE()),
                row.carNode(),
                row.carStart(),
                formatValue(row.carE()),
                formatPercentage(saved),
                row.reason()
            });
        }

        updateResultTableRowHeights();

        String text = String.format(
                java.util.Locale.ROOT,
                "Source: %s  |  Round-Robin: %s gCO2"
                + "  |  Carbon-aware: %s gCO2"
                + "  |  Reduction: %s"
                + "  |  DSU groups: %d"
                + "  |  Deferred: %d",
                sourceName,
                formatValue(result.totalDefault),
                formatValue(result.totalCarbon),
                formatPercentage(result.reductionPct()),
                result.groups,
                result.deferredCount
        );

        if (!result.warnings.isEmpty()) {
            text += "  |  Warnings: " + result.warnings.size();
        }

        summary.setForeground(GREEN);
        summary.setText(text);

        summary.setToolTipText(
                result.warnings.isEmpty()
                ? null
                : buildWarningTooltip(result.warnings)
        );

        chart.setResult(result);
    }

    private void updateResultTableRowHeights() {

        findAndUpdateTable(this);
    }

    private void findAndUpdateTable(java.awt.Container container) {

        for (java.awt.Component component : container.getComponents()) {

            if (component instanceof JTable table) {
                updateReasonRowHeights(table);
            }

            if (component instanceof java.awt.Container child) {
                findAndUpdateTable(child);
            }
        }
    }

    private String formatValue(double value) {

        if (!Double.isFinite(value)) {
            return "N/A";
        }

        return String.format(
                java.util.Locale.ROOT,
                "%.1f",
                value
        );
    }

    private String formatPercentage(double value) {

        if (!Double.isFinite(value)) {
            return "N/A";
        }

        return String.format(
                java.util.Locale.ROOT,
                "%.1f%%",
                value
        );
    }

    private String buildWarningTooltip(List<String> warnings) {

        StringBuilder html = new StringBuilder("<html><body>");

        for (String warning : warnings) {
            html.append(escapeHtml(warning));
            html.append("<br>");
        }

        html.append("</body></html>");

        return html.toString();
    }

    private String escapeHtml(String value) {

        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private String safeMessage(Throwable error) {

        String message = error.getMessage();

        if (message == null || message.isBlank()) {
            return error.getClass().getSimpleName();
        }

        return message;
    }

    private void showError(String title, Throwable error) {

        String message = safeMessage(error);

        summary.setForeground(CORAL);
        summary.setText(title + ": " + message);

        JOptionPane.showMessageDialog(
                this,
                message,
                title,
                JOptionPane.ERROR_MESSAGE
        );
    }

    public static void main(String[] args) {

        SwingUtilities.invokeLater(() -> {

            MainFrame frame = new MainFrame();
            frame.setVisible(true);
        });
    }
}
