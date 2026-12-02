package agent.tools;

import agent.model.Assignment;
import agent.tools.ProductivityCalculator.CalculationResult;
import agent.util.JsonUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Manages pending student assignments and exposes productivity-based effort
 * estimation both to the desktop UI and as callable tools for the Gemini AI agent.
 *
 * <p>Data is persisted locally in JSON format so changes survive restarts.
 */
public class PendingAssignmentsTool {

    private final Path storagePath;
    private final List<Assignment> assignments = new ArrayList<>();
    private int nextSequence = 1;

    /**
     * Initializes the tool using the given JSON storage file.
     * If the file does not exist yet, default sample assignments are created.
     *
     * @param storagePath Path to the JSON file used to store assignments.
     */
    public PendingAssignmentsTool(Path storagePath) {
        this.storagePath = storagePath;
        loadOrSeed();
    }

    /**
     * Returns a snapshot of all assignments (both pending and completed).
     */
    public synchronized List<Assignment> getAllAssignments() {
        return new ArrayList<>(assignments);
    }

    /**
     * Returns only assignments that have not yet been marked completed.
     */
    public synchronized List<Assignment> getPendingAssignments() {
        List<Assignment> pending = new ArrayList<>();
        for (Assignment a : assignments) {
            if (!a.isCompleted()) {
                pending.add(a);
            }
        }
        return pending;
    }

    /**
     * Adds a new assignment and persists the updated list.
     *
     * @param course         Course code (e.g., "COP1800C").
     * @param title          Assignment title.
     * @param estimatedHours Base hours estimated at 100% productivity.
     * @param dueDate        Target due date.
     * @return Newly created {@link Assignment}.
     */
    public synchronized Assignment addAssignment(
            String course,
            String title,
            double estimatedHours,
            String dueDate
    ) {
        String id = "ASG-" + (nextSequence++);
        Assignment created = new Assignment(id, course, title, estimatedHours, dueDate, false);
        assignments.add(created);
        save();
        return created;
    }

    /**
     * Marks an assignment as completed by its ID.
     *
     * @param id Assignment ID (case-insensitive).
     * @return {@code true} if found and updated, {@code false} otherwise.
     */
    public synchronized boolean markCompleted(String id) {
        Assignment found = findById(id);
        if (found == null) {
            return false;
        }
        found.setCompleted(true);
        save();
        return true;
    }

    /**
     * Toggles the completion state of an assignment by its ID.
     *
     * @param id Assignment ID.
     * @return {@code true} if found and toggled, {@code false} otherwise.
     */
    public synchronized boolean toggleCompleted(String id) {
        Assignment found = findById(id);
        if (found == null) {
            return false;
        }
        found.setCompleted(!found.isCompleted());
        save();
        return true;
    }

    /**
     * Deletes an assignment by its ID.
     *
     * @param id Assignment ID.
     * @return {@code true} if removed, {@code false} if not found.
     */
    public synchronized boolean deleteAssignment(String id) {
        Assignment found = findById(id);
        if (found == null) {
            return false;
        }
        assignments.remove(found);
        save();
        return true;
    }

    /**
     * Calculates actual hours required for a single task using the COP1800C formula.
     *
     * @param taskHours              Estimated task hours.
     * @param productivityPercentage Productivity percentage (e.g., 80 for 80%).
     * @return Calculation breakdown.
     */
    public CalculationResult calculateSingleTask(double taskHours, double productivityPercentage) {
        return ProductivityCalculator.calculateFromPercent(taskHours, productivityPercentage);
    }

    /**
     * Computes actual hours required across all currently pending assignments
     * for a given productivity percentage.
     *
     * @param productivityPercentage Person's productivity percentage (must be > 0).
     * @return Structured workload summary map containing totals and per-task details.
     */
    public synchronized Map<String, Object> calculatePendingWorkload(double productivityPercentage) {
        List<Assignment> pending = getPendingAssignments();
        double totalBaseHours = 0.0;
        double totalActualHours = 0.0;
        List<Map<String, Object>> breakdown = new ArrayList<>();

        for (Assignment a : pending) {
            CalculationResult calc = ProductivityCalculator.calculateFromPercent(
                    a.getEstimatedHours(),
                    productivityPercentage
            );
            totalBaseHours += a.getEstimatedHours();
            totalActualHours += calc.actualHoursRequired();

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", a.getId());
            item.put("course", a.getCourse());
            item.put("title", a.getTitle());
            item.put("dueDate", a.getDueDate());
            item.put("taskHours", ProductivityCalculator.roundTwoDecimals(a.getEstimatedHours()));
            item.put("actualHoursRequired", ProductivityCalculator.roundTwoDecimals(calc.actualHoursRequired()));
            breakdown.add(item);
        }

        // Validate productivity even when pending list is empty so callers receive consistent validation.
        ProductivityCalculator.calculateFromPercent(0.0, productivityPercentage);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("pendingCount", pending.size());
        summary.put("productivityPercentage", productivityPercentage);
        summary.put("totalTaskHours", ProductivityCalculator.roundTwoDecimals(totalBaseHours));
        summary.put("totalActualHoursRequired", ProductivityCalculator.roundTwoDecimals(totalActualHours));
        summary.put("assignments", breakdown);
        return summary;
    }

    /**
     * Builds the Gemini Function Calling declarations exposed by this tool.
     *
     * @return List of function declaration maps compatible with Gemini {@code tools}.
     */
    public List<Map<String, Object>> getToolDeclarations() {
        List<Map<String, Object>> declarations = new ArrayList<>();

        declarations.add(buildDeclaration(
                "get_pending_assignments",
                "Returns all currently pending assignments with their id, course, title, estimated task hours, and due date.",
                Map.of(),
                List.of()
        ));

        declarations.add(buildDeclaration(
                "calculate_task_hours",
                "Computes actual hours required to complete a task based on productivity percentage using the formula: actualHours = taskHours / (productivityPercentage / 100).",
                Map.of(
                        "taskHours", schemaProp("NUMBER", "Base estimated task hours (must be >= 0)."),
                        "productivityPercentage", schemaProp("NUMBER", "Person's productivity percentage, e.g., 80 for 80% (must be > 0).")
                ),
                List.of("taskHours", "productivityPercentage")
        ));

        declarations.add(buildDeclaration(
                "calculate_pending_workload",
                "Computes the total actual hours required for all pending assignments at the given productivity percentage, plus a per-assignment breakdown.",
                Map.of(
                        "productivityPercentage", schemaProp("NUMBER", "Person's productivity percentage, e.g., 75 for 75% (must be > 0).")
                ),
                List.of("productivityPercentage")
        ));

        declarations.add(buildDeclaration(
                "add_assignment",
                "Adds a new pending assignment to the tracker.",
                Map.of(
                        "course", schemaProp("STRING", "Course code, e.g., COP1800C."),
                        "title", schemaProp("STRING", "Assignment title."),
                        "estimatedHours", schemaProp("NUMBER", "Base estimated hours at 100% productivity (must be > 0)."),
                        "dueDate", schemaProp("STRING", "Optional due date, e.g., 2026-12-10.")
                ),
                List.of("course", "title", "estimatedHours")
        ));

        declarations.add(buildDeclaration(
                "complete_assignment",
                "Marks a pending assignment as completed by its ID (e.g., ASG-1).",
                Map.of(
                        "id", schemaProp("STRING", "Assignment ID such as ASG-1.")
                ),
                List.of("id")
        ));

        return declarations;
    }

    /**
     * Executes one of the declared agent tools by name with JSON-deserialized arguments.
     *
     * @param toolName Function name requested by Gemini.
     * @param args     Argument map from the function call.
     * @return Structured result map to send back as a {@code functionResponse}.
     */
    public Map<String, Object> executeTool(String toolName, Map<String, Object> args) {
        Map<String, Object> safeArgs = (args == null) ? Map.of() : args;
        try {
            return switch (toolName) {
                case "get_pending_assignments" -> {
                    List<Map<String, Object>> list = new ArrayList<>();
                    for (Assignment a : getPendingAssignments()) {
                        list.add(assignmentToMap(a));
                    }
                    Map<String, Object> res = new LinkedHashMap<>();
                    res.put("pendingCount", list.size());
                    res.put("assignments", list);
                    yield res;
                }
                case "calculate_task_hours" -> {
                    double taskHours = toDouble(safeArgs.get("taskHours"), "taskHours");
                    double productivity = toDouble(safeArgs.get("productivityPercentage"), "productivityPercentage");
                    CalculationResult calc = calculateSingleTask(taskHours, productivity);

                    Map<String, Object> res = new LinkedHashMap<>();
                    res.put("taskHours", ProductivityCalculator.roundTwoDecimals(calc.taskHours()));
                    res.put("productivityPercentage", calc.productivityPercentage());
                    res.put("productivityRatio", calc.productivityRatio());
                    res.put("actualHoursRequired", ProductivityCalculator.roundTwoDecimals(calc.actualHoursRequired()));
                    res.put("formula", calc.formatBreakdown());
                    yield res;
                }
                case "calculate_pending_workload" -> {
                    double productivity = toDouble(safeArgs.get("productivityPercentage"), "productivityPercentage");
                    yield calculatePendingWorkload(productivity);
                }
                case "add_assignment" -> {
                    String course = toStringArg(safeArgs.get("course"), "course");
                    String title = toStringArg(safeArgs.get("title"), "title");
                    double hours = toDouble(safeArgs.get("estimatedHours"), "estimatedHours");
                    Object dueRaw = safeArgs.get("dueDate");
                    String dueDate = (dueRaw == null) ? "TBD" : String.valueOf(dueRaw);
                    Assignment created = addAssignment(course, title, hours, dueDate);

                    Map<String, Object> res = new LinkedHashMap<>();
                    res.put("status", "created");
                    res.put("assignment", assignmentToMap(created));
                    yield res;
                }
                case "complete_assignment" -> {
                    String id = toStringArg(safeArgs.get("id"), "id");
                    boolean updated = markCompleted(id);
                    Map<String, Object> res = new LinkedHashMap<>();
                    res.put("status", updated ? "completed" : "not_found");
                    res.put("id", id);
                    yield res;
                }
                default -> Map.of("error", "Unknown tool: " + toolName);
            };
        } catch (IllegalArgumentException ex) {
            return Map.of("error", ex.getMessage());
        }
    }

    private Assignment findById(String id) {
        if (id == null) {
            return null;
        }
        String normalized = id.trim();
        for (Assignment a : assignments) {
            if (a.getId().equalsIgnoreCase(normalized)) {
                return a;
            }
        }
        return null;
    }

    private void loadOrSeed() {
        if (storagePath != null && Files.isRegularFile(storagePath)) {
            try {
                String content = Files.readString(storagePath, StandardCharsets.UTF_8);
                Object parsed = JsonUtil.parse(content);
                if (parsed instanceof List<?> list) {
                    for (Object item : list) {
                        if (item instanceof Map<?, ?> map) {
                            Assignment loaded = mapToAssignment(map);
                            assignments.add(loaded);
                            updateSequenceFromId(loaded.getId());
                        }
                    }
                    return;
                }
            } catch (Exception ignored) {
                // If existing storage is unreadable or corrupt, re-seed cleanly.
                assignments.clear();
            }
        }

        // Seed realistic initial assignments so the prototype is immediately demonstrable.
        assignments.add(new Assignment(
                "ASG-1",
                "COP1800C",
                "Productivity Hours Calculator & Pseudocode Design",
                4.0,
                "2026-12-05",
                false
        ));
        assignments.add(new Assignment(
                "ASG-2",
                "COP1800C",
                "Swing UI & AI Agent Integration Testing",
                6.0,
                "2026-12-08",
                false
        ));
        assignments.add(new Assignment(
                "ASG-3",
                "KULAC-AI",
                "Prepare Final Project Presentation",
                2.5,
                "2026-12-10",
                false
        ));
        nextSequence = 4;
        save();
    }

    private void save() {
        if (storagePath == null) {
            return;
        }
        try {
            Path parent = storagePath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            List<Map<String, Object>> serialized = new ArrayList<>();
            for (Assignment a : assignments) {
                serialized.add(assignmentToMap(a));
            }
            Files.writeString(storagePath, JsonUtil.stringifyPretty(serialized), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // Keep in-memory state working even if disk write fails.
        }
    }

    private void updateSequenceFromId(String id) {
        if (id != null && id.toUpperCase().startsWith("ASG-")) {
            try {
                int num = Integer.parseInt(id.substring(4));
                if (num >= nextSequence) {
                    nextSequence = num + 1;
                }
            } catch (NumberFormatException ignored) {
                // Ignore custom IDs that do not follow ASG-<number>.
            }
        }
    }

    private static Map<String, Object> assignmentToMap(Assignment a) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", a.getId());
        map.put("course", a.getCourse());
        map.put("title", a.getTitle());
        map.put("estimatedHours", a.getEstimatedHours());
        map.put("dueDate", a.getDueDate());
        map.put("completed", a.isCompleted());
        return map;
    }

    private static Assignment mapToAssignment(Map<?, ?> map) {
        String id = String.valueOf(map.get("id"));
        String course = String.valueOf(map.get("course"));
        String title = String.valueOf(map.get("title"));
        double hours = ((Number) map.get("estimatedHours")).doubleValue();
        Object dueObj = map.get("dueDate");
        String dueDate = (dueObj == null) ? "TBD" : String.valueOf(dueObj);
        boolean completed = Boolean.TRUE.equals(map.get("completed"));
        return new Assignment(id, course, title, hours, dueDate, completed);
    }

    private static Map<String, Object> buildDeclaration(
            String name,
            String description,
            Map<String, Object> properties,
            List<String> required
    ) {
        Map<String, Object> parameters = new LinkedHashMap<>();
        parameters.put("type", "OBJECT");
        parameters.put("properties", properties);
        if (!required.isEmpty()) {
            parameters.put("required", required);
        }

        Map<String, Object> declaration = new LinkedHashMap<>();
        declaration.put("name", name);
        declaration.put("description", description);
        declaration.put("parameters", parameters);
        return declaration;
    }

    private static Map<String, Object> schemaProp(String type, String description) {
        Map<String, Object> prop = new LinkedHashMap<>();
        prop.put("type", type);
        prop.put("description", description);
        return prop;
    }

    private static double toDouble(Object raw, String fieldName) {
        if (raw instanceof Number num) {
            return num.doubleValue();
        }
        if (raw instanceof String str && !str.isBlank()) {
            try {
                return Double.parseDouble(str.trim());
            } catch (NumberFormatException ignored) {
                // Throw unified error below.
            }
        }
        throw new IllegalArgumentException("Invalid or missing numeric argument: " + fieldName);
    }

    private static String toStringArg(Object raw, String fieldName) {
        if (raw == null || String.valueOf(raw).isBlank()) {
            throw new IllegalArgumentException("Invalid or missing text argument: " + fieldName);
        }
        return String.valueOf(raw).trim();
    }
}
