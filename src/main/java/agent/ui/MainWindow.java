package agent.ui;

import agent.controller.AgentController;
import agent.controller.AgentController.ChatTurnResult;
import agent.model.Assignment;
import agent.tools.ProductivityCalculator;
import agent.tools.ProductivityCalculator.CalculationResult;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.List;
import java.util.Map;

/**
 * Main Swing desktop window combining:
 * <ul>
 *   <li>Left: COP1800C Pending Assignments Tracker &amp; Productivity Hours Calculator UI.</li>
 *   <li>Right: Interactive Gemini AI Study Agent chat powered by Function Calling.</li>
 * </ul>
 */
public class MainWindow extends JFrame {

    private static final Color HEADER_BG = new Color(24, 34, 56);
    private static final Color ACCENT_BLUE = new Color(37, 99, 235);
    private static final Color STATUS_OK = new Color(22, 163, 74);
    private static final Color STATUS_WARN = new Color(217, 119, 6);

    private final AgentController controller;

    // Productivity & Table components
    private final JTextField globalProductivityField = new JTextField("80", 6);
    private final DefaultTableModel tableModel;
    private final JTable assignmentsTable;
    private final JLabel summaryLabel = new JLabel();

    // Quick Single-Task Calculator components (COP1800C formula showcase)
    private final JTextField calcHoursField = new JTextField("8", 6);
    private final JTextField calcProductivityField = new JTextField("80", 6);
    private final JLabel calcResultLabel = new JLabel("Enter task hours and productivity % to compute.");

    // Add Assignment form components
    private final JTextField courseField = new JTextField("COP1800C", 8);
    private final JTextField titleField = new JTextField(16);
    private final JTextField hoursField = new JTextField("4", 5);
    private final JTextField dueField = new JTextField("2026-12-12", 9);

    // AI Chat components
    private final JTextArea chatArea = new JTextArea();
    private final JTextField chatInputField = new JTextField();
    private final JButton sendButton = new JButton("Send");

    /**
     * Constructs and lays out the main application frame.
     *
     * @param controller Application controller coordinating tools and Gemini AI.
     */
    public MainWindow(AgentController controller) {
        super("AI-Java-Agent-KULAC | COP1800C Productivity & Assignment Planner");
        this.controller = controller;

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(1080, 700));
        setSize(1200, 760);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(0, 0));

        // Build non-editable table model for assignments.
        String[] columns = {
                "ID", "Course", "Assignment Title", "Task Hours", "Actual Hours", "Due Date", "Status"
        };
        this.tableModel = new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        this.assignmentsTable = new JTable(tableModel);
        this.assignmentsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.assignmentsTable.setRowHeight(24);
        this.assignmentsTable.getColumnModel().getColumn(0).setPreferredWidth(65);
        this.assignmentsTable.getColumnModel().getColumn(1).setPreferredWidth(85);
        this.assignmentsTable.getColumnModel().getColumn(2).setPreferredWidth(230);

        add(buildHeaderPanel(), BorderLayout.NORTH);
        add(buildMainSplitPane(), BorderLayout.CENTER);

        // Initial data load & initial calculation display.
        refreshAssignmentsTable();
        runSingleTaskCalculation();
        appendSystemWelcome();
    }

    private JPanel buildHeaderPanel() {
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(HEADER_BG);
        header.setBorder(new EmptyBorder(12, 16, 12, 16));

        JLabel title = new JLabel("KULAC AI Java Agent — Pending Assignments & Productivity Estimator");
        title.setForeground(Color.WHITE);
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));

        JLabel subtitle = new JLabel("COP1800C Software Requirements Integration: Actual Hours = Task Hours / (Productivity % / 100)");
        subtitle.setForeground(new Color(203, 213, 225));
        subtitle.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));

        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        left.add(title);
        left.add(Box.createVerticalStrut(3));
        left.add(subtitle);

        JLabel statusBadge = new JLabel();
        statusBadge.setOpaque(true);
        statusBadge.setBorder(new EmptyBorder(5, 10, 5, 10));
        statusBadge.setForeground(Color.WHITE);
        statusBadge.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        if (controller.isAiConfigured()) {
            statusBadge.setText("Gemini Connected (" + controller.getModelName() + ")");
            statusBadge.setBackground(STATUS_OK);
        } else {
            statusBadge.setText("Offline Calculator Mode (Set GEMINI_API_KEY in .env)");
            statusBadge.setBackground(STATUS_WARN);
        }

        header.add(left, BorderLayout.WEST);
        header.add(statusBadge, BorderLayout.EAST);
        return header;
    }

    private JSplitPane buildMainSplitPane() {
        JPanel leftPanel = buildAssignmentsAndCalculatorPanel();
        JPanel rightPanel = buildChatPanel();

        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftPanel, rightPanel);
        splitPane.setResizeWeight(0.57);
        splitPane.setDividerLocation(680);
        splitPane.setBorder(new EmptyBorder(8, 8, 8, 8));
        return splitPane;
    }

    private JPanel buildAssignmentsAndCalculatorPanel() {
        JPanel container = new JPanel(new BorderLayout(8, 8));
        container.setBorder(new EmptyBorder(4, 4, 4, 8));

        // 1. Top bar: Global productivity filter/recalculation
        JPanel productivityBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        productivityBar.setBorder(BorderFactory.createTitledBorder("Workload Productivity Setting"));
        productivityBar.add(new JLabel("Current Productivity (%):"));
        productivityBar.add(globalProductivityField);

        JButton recalcButton = new JButton("Recalculate Workload");
        recalcButton.addActionListener(e -> refreshAssignmentsTable());
        productivityBar.add(recalcButton);

        // 2. Center: Assignments JTable + action buttons + summary
        JPanel tablePanel = new JPanel(new BorderLayout(6, 6));
        tablePanel.setBorder(BorderFactory.createTitledBorder("Pending & Completed Assignments"));
        tablePanel.add(new JScrollPane(assignmentsTable), BorderLayout.CENTER);

        JPanel tableFooter = new JPanel(new BorderLayout(4, 4));
        JPanel tableButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        JButton toggleBtn = new JButton("Toggle Complete");
        toggleBtn.addActionListener(e -> handleToggleSelected());
        JButton deleteBtn = new JButton("Delete Selected");
        deleteBtn.addActionListener(e -> handleDeleteSelected());
        tableButtons.add(toggleBtn);
        tableButtons.add(deleteBtn);

        summaryLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        summaryLabel.setBorder(new EmptyBorder(4, 6, 2, 6));

        tableFooter.add(tableButtons, BorderLayout.NORTH);
        tableFooter.add(summaryLabel, BorderLayout.SOUTH);
        tablePanel.add(tableFooter, BorderLayout.SOUTH);

        // 3. Bottom: Quick Single-Task Calculator + Add Assignment Form
        JPanel bottomForms = new JPanel();
        bottomForms.setLayout(new BoxLayout(bottomForms, BoxLayout.Y_AXIS));
        bottomForms.add(buildSingleTaskCalculatorCard());
        bottomForms.add(Box.createVerticalStrut(6));
        bottomForms.add(buildAddAssignmentCard());

        container.add(productivityBar, BorderLayout.NORTH);
        container.add(tablePanel, BorderLayout.CENTER);
        container.add(bottomForms, BorderLayout.SOUTH);
        return container;
    }

    private JPanel buildSingleTaskCalculatorCard() {
        JPanel card = new JPanel(new BorderLayout(6, 6));
        TitledBorder border = BorderFactory.createTitledBorder("Single-Task Effort Calculator (COP1800C Requirement)");
        card.setBorder(border);

        JPanel inputs = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        inputs.add(new JLabel("Task Hours:"));
        inputs.add(calcHoursField);
        inputs.add(new JLabel("Productivity (%):"));
        inputs.add(calcProductivityField);

        JButton calculateBtn = new JButton("Calculate Actual Hours");
        calculateBtn.setBackground(ACCENT_BLUE);
        calculateBtn.addActionListener(e -> runSingleTaskCalculation());
        inputs.add(calculateBtn);

        calcResultLabel.setBorder(new EmptyBorder(2, 8, 6, 8));
        calcResultLabel.setFont(new Font(Font.MONOSPACED, Font.BOLD, 12));
        calcResultLabel.setForeground(new Color(30, 64, 175));

        card.add(inputs, BorderLayout.NORTH);
        card.add(calcResultLabel, BorderLayout.SOUTH);
        return card;
    }

    private JPanel buildAddAssignmentCard() {
        JPanel card = new JPanel(new GridBagLayout());
        card.setBorder(BorderFactory.createTitledBorder("Add New Assignment"));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 4, 4, 4);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        gbc.gridx = 0; gbc.gridy = 0;
        card.add(new JLabel("Course:"), gbc);
        gbc.gridx = 1;
        card.add(courseField, gbc);

        gbc.gridx = 2;
        card.add(new JLabel("Title:"), gbc);
        gbc.gridx = 3; gbc.weightx = 1.0;
        card.add(titleField, gbc);

        gbc.gridx = 0; gbc.gridy = 1; gbc.weightx = 0;
        card.add(new JLabel("Est. Hours:"), gbc);
        gbc.gridx = 1;
        card.add(hoursField, gbc);

        gbc.gridx = 2;
        card.add(new JLabel("Due Date:"), gbc);
        gbc.gridx = 3;
        JPanel dueAndBtn = new JPanel(new BorderLayout(6, 0));
        dueAndBtn.add(dueField, BorderLayout.CENTER);
        JButton addBtn = new JButton("Add Assignment");
        addBtn.addActionListener(e -> handleAddAssignment());
        dueAndBtn.add(addBtn, BorderLayout.EAST);
        card.add(dueAndBtn, gbc);

        return card;
    }

    private JPanel buildChatPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createTitledBorder("Gemini Study Agent (Tool-Calling Chat)"));

        chatArea.setEditable(false);
        chatArea.setLineWrap(true);
        chatArea.setWrapStyleWord(true);
        chatArea.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        chatArea.setMargin(new Insets(8, 8, 8, 8));

        JPanel quickActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        JButton estimateAllBtn = new JButton("Estimate Pending Workload");
        estimateAllBtn.addActionListener(e -> {
            String prodText = globalProductivityField.getText().trim();
            sendChatPrompt(
                    "Check my pending assignments and calculate the total actual hours needed at "
                            + prodText + "% productivity."
            );
        });

        JButton planBtn = new JButton("Suggest Study Order");
        planBtn.addActionListener(e ->
                sendChatPrompt("Review my pending assignments and suggest a prioritized study plan.")
        );

        JButton clearBtn = new JButton("Clear Chat");
        clearBtn.addActionListener(e -> {
            controller.clearConversation();
            chatArea.setText("");
            appendSystemWelcome();
        });

        quickActions.add(estimateAllBtn);
        quickActions.add(planBtn);
        quickActions.add(clearBtn);

        JPanel inputBar = new JPanel(new BorderLayout(6, 0));
        chatInputField.addActionListener(e -> sendChatPrompt(chatInputField.getText()));
        sendButton.addActionListener(e -> sendChatPrompt(chatInputField.getText()));
        inputBar.add(chatInputField, BorderLayout.CENTER);
        inputBar.add(sendButton, BorderLayout.EAST);

        panel.add(quickActions, BorderLayout.NORTH);
        panel.add(new JScrollPane(chatArea), BorderLayout.CENTER);
        panel.add(inputBar, BorderLayout.SOUTH);
        return panel;
    }

    private void runSingleTaskCalculation() {
        try {
            double taskHours = Double.parseDouble(calcHoursField.getText().trim());
            double productivity = Double.parseDouble(calcProductivityField.getText().trim());
            CalculationResult result = controller.calculateSingleTaskHours(taskHours, productivity);
            calcResultLabel.setForeground(new Color(30, 64, 175));
            calcResultLabel.setText(result.formatBreakdown());
        } catch (NumberFormatException ex) {
            calcResultLabel.setForeground(Color.RED.darker());
            calcResultLabel.setText("Error: Enter valid numeric values for Task Hours and Productivity %.");
        } catch (IllegalArgumentException ex) {
            calcResultLabel.setForeground(Color.RED.darker());
            calcResultLabel.setText("Error: " + ex.getMessage());
        }
    }

    private void refreshAssignmentsTable() {
        double productivity;
        try {
            productivity = Double.parseDouble(globalProductivityField.getText().trim());
            if (productivity <= 0) {
                throw new IllegalArgumentException("Productivity percentage must be greater than 0.");
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(
                    this,
                    "Please enter a valid positive number for Current Productivity (%).",
                    "Invalid Productivity",
                    JOptionPane.WARNING_MESSAGE
            );
            return;
        }

        tableModel.setRowCount(0);
        List<Assignment> all = controller.getAllAssignments();

        for (Assignment a : all) {
            CalculationResult calc = controller.calculateSingleTaskHours(a.getEstimatedHours(), productivity);
            tableModel.addRow(new Object[]{
                    a.getId(),
                    a.getCourse(),
                    a.getTitle(),
                    String.format("%.2f h", a.getEstimatedHours()),
                    a.isCompleted()
                            ? "0.00 h (Done)"
                            : String.format("%.2f h", ProductivityCalculator.roundTwoDecimals(calc.actualHoursRequired())),
                    a.getDueDate(),
                    a.isCompleted() ? "Completed" : "Pending"
            });
        }

        Map<String, Object> workload = controller.calculatePendingWorkload(productivity);
        summaryLabel.setText(String.format(
                "Pending: %s | Base Task Hours: %s h | Actual Hours Required (@ %.1f%%): %s h",
                workload.get("pendingCount"),
                workload.get("totalTaskHours"),
                productivity,
                workload.get("totalActualHoursRequired")
        ));
    }

    private void handleAddAssignment() {
        try {
            String course = courseField.getText().trim();
            String title = titleField.getText().trim();
            double hours = Double.parseDouble(hoursField.getText().trim());
            String due = dueField.getText().trim();

            controller.addAssignment(course, title, hours, due);
            titleField.setText("");
            refreshAssignmentsTable();
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(
                    this,
                    "Estimated hours must be a valid number greater than 0.",
                    "Validation Error",
                    JOptionPane.ERROR_MESSAGE
            );
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(
                    this,
                    ex.getMessage(),
                    "Validation Error",
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    private void handleToggleSelected() {
        int row = assignmentsTable.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Select an assignment row first.");
            return;
        }
        String id = String.valueOf(tableModel.getValueAt(row, 0));
        controller.toggleAssignmentCompleted(id);
        refreshAssignmentsTable();
    }

    private void handleDeleteSelected() {
        int row = assignmentsTable.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Select an assignment row first.");
            return;
        }
        String id = String.valueOf(tableModel.getValueAt(row, 0));
        controller.deleteAssignment(id);
        refreshAssignmentsTable();
    }

    private void sendChatPrompt(String rawPrompt) {
        String prompt = (rawPrompt == null) ? "" : rawPrompt.trim();
        if (prompt.isEmpty()) {
            return;
        }

        chatInputField.setText("");
        setChatInputEnabled(false);
        appendChat("You", prompt);

        // Execute Gemini API + tool calling off the Swing Event Dispatch Thread.
        SwingWorker<ChatTurnResult, Void> worker = new SwingWorker<>() {
            @Override
            protected ChatTurnResult doInBackground() throws Exception {
                return controller.sendUserMessage(prompt);
            }

            @Override
            protected void done() {
                try {
                    ChatTurnResult result = get();
                    if (!result.toolLogs().isEmpty()) {
                        appendChat("Tools Executed", String.join("\n", result.toolLogs()));
                    }
                    appendChat("KULAC Agent", result.reply());
                    if (result.assignmentsModified()) {
                        refreshAssignmentsTable();
                    }
                } catch (Exception ex) {
                    Throwable cause = (ex.getCause() != null) ? ex.getCause() : ex;
                    appendChat("Error", cause.getMessage());
                } finally {
                    setChatInputEnabled(true);
                    chatInputField.requestFocusInWindow();
                }
            }
        };
        worker.execute();
    }

    private void setChatInputEnabled(boolean enabled) {
        chatInputField.setEnabled(enabled);
        sendButton.setEnabled(enabled);
    }

    private void appendSystemWelcome() {
        appendChat(
                "System",
                "Welcome to KULAC AI Java Agent!\n"
                        + "- Use the left panel to manage assignments and compute Actual Hours = Task Hours / (Productivity % / 100).\n"
                        + "- Use this chat to ask Gemini to calculate task hours, summarize pending workload, or add/complete assignments."
        );
    }

    private void appendChat(String speaker, String message) {
        chatArea.append("[" + speaker + "]\n" + message + "\n\n");
        chatArea.setCaretPosition(chatArea.getDocument().getLength());
    }
}
