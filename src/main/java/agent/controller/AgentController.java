package agent.controller;

import agent.gemini.GeminiClient;
import agent.gemini.GeminiClient.FunctionCallRequest;
import agent.gemini.GeminiClient.ModelResponse;
import agent.model.Assignment;
import agent.tools.PendingAssignmentsTool;
import agent.tools.ProductivityCalculator.CalculationResult;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Coordinates interactions between the Swing UI ({@link agent.ui.MainWindow}),
 * the Gemini LLM client ({@link GeminiClient}), and local tools
 * ({@link PendingAssignmentsTool}).
 *
 * <p>Implements a bounded function-calling agent loop so Gemini can inspect
 * pending assignments, compute productivity-adjusted hours, and update tasks.
 */
public class AgentController {

    private static final int MAX_TOOL_ITERATIONS = 5;

    private static final String SYSTEM_INSTRUCTION = """
            You are KULAC Study Assistant, a concise and helpful Java academic AI agent for COP1800C.
            You help students track pending assignments and estimate real completion hours using the
            required productivity formula:
              actualHoursRequired = taskHours / (productivityPercentage / 100).
            Always use the provided tools to inspect pending assignments, compute task hours,
            add assignments, or mark them completed rather than guessing numbers.
            Respond clearly in English and show the exact hours returned by the tools.
            """;

    /**
     * Result of a single user chat turn, including any tool calls executed
     * during reasoning so the UI can display an execution trace.
     */
    public record ChatTurnResult(String reply, List<String> toolLogs, boolean assignmentsModified) {
    }

    private final PendingAssignmentsTool assignmentsTool;
    private final GeminiClient geminiClient;
    private final List<Map<String, Object>> conversationHistory = new ArrayList<>();

    /**
     * Creates an {@link AgentController} wiring the assignments tool and Gemini client.
     *
     * @param assignmentsTool Domain tool managing assignments and effort calculations.
     * @param geminiClient    Gemini API client.
     */
    public AgentController(PendingAssignmentsTool assignmentsTool, GeminiClient geminiClient) {
        this.assignmentsTool = assignmentsTool;
        this.geminiClient = geminiClient;
    }

    public boolean isAiConfigured() {
        return geminiClient.isConfigured();
    }

    public String getModelName() {
        return geminiClient.getModel();
    }

    public List<Assignment> getAllAssignments() {
        return assignmentsTool.getAllAssignments();
    }

    public Assignment addAssignment(String course, String title, double estimatedHours, String dueDate) {
        return assignmentsTool.addAssignment(course, title, estimatedHours, dueDate);
    }

    public boolean toggleAssignmentCompleted(String id) {
        return assignmentsTool.toggleCompleted(id);
    }

    public boolean deleteAssignment(String id) {
        return assignmentsTool.deleteAssignment(id);
    }

    public CalculationResult calculateSingleTaskHours(double taskHours, double productivityPercentage) {
        return assignmentsTool.calculateSingleTask(taskHours, productivityPercentage);
    }

    public Map<String, Object> calculatePendingWorkload(double productivityPercentage) {
        return assignmentsTool.calculatePendingWorkload(productivityPercentage);
    }

    /**
     * Clears the multi-turn Gemini conversation history.
     */
    public synchronized void clearConversation() {
        conversationHistory.clear();
    }

    /**
     * Sends a user message to the Gemini agent and executes any requested tool calls
     * until Gemini produces a final text reply or reaches {@code MAX_TOOL_ITERATIONS}.
     *
     * @param userMessage Natural-language prompt from the user.
     * @return {@link ChatTurnResult} containing the assistant reply and tool trace.
     * @throws IOException          if the Gemini request fails.
     * @throws InterruptedException if the request thread is interrupted.
     */
    public synchronized ChatTurnResult sendUserMessage(String userMessage)
            throws IOException, InterruptedException {
        if (userMessage == null || userMessage.isBlank()) {
            throw new IllegalArgumentException("Message must not be empty.");
        }

        if (!geminiClient.isConfigured()) {
            return new ChatTurnResult(
                    "AI chat is currently in Offline Mode because GEMINI_API_KEY is not set in .env.\n"
                            + "You can still use the full Pending Assignments & Productivity Calculator on the left, "
                            + "or add your API key in .env and restart to enable Gemini chat.",
                    List.of(),
                    false
            );
        }

        // Work on a copy of history so failed network requests do not leave half-turns behind.
        List<Map<String, Object>> workingHistory = new ArrayList<>(conversationHistory);
        workingHistory.add(buildTextTurn("user", userMessage.trim()));

        List<String> toolLogs = new ArrayList<>();
        boolean modified = false;
        List<Map<String, Object>> declarations = assignmentsTool.getToolDeclarations();

        for (int step = 0; step < MAX_TOOL_ITERATIONS; step++) {
            ModelResponse response = geminiClient.generateContent(
                    SYSTEM_INSTRUCTION,
                    workingHistory,
                    declarations
            );

            // Preserve the exact model content (including functionCall and thoughtSignature if any).
            workingHistory.add(response.rawContent());

            if (!response.hasFunctionCalls()) {
                commitHistory(workingHistory);
                String replyText = response.text().isBlank()
                        ? "(No text response returned by Gemini.)"
                        : response.text();
                return new ChatTurnResult(replyText, toolLogs, modified);
            }

            List<Map<String, Object>> responseParts = new ArrayList<>();
            for (FunctionCallRequest call : response.functionCalls()) {
                Map<String, Object> toolOutput = assignmentsTool.executeTool(call.name(), call.args());
                toolLogs.add(call.name() + "(" + call.args() + ")");

                if ("add_assignment".equals(call.name()) || "complete_assignment".equals(call.name())) {
                    modified = true;
                }

                Map<String, Object> fnResponse = new LinkedHashMap<>();
                fnResponse.put("name", call.name());
                fnResponse.put("response", Map.of("result", toolOutput));

                responseParts.add(Map.of("functionResponse", fnResponse));
            }

            Map<String, Object> toolTurn = new LinkedHashMap<>();
            toolTurn.put("role", "user");
            toolTurn.put("parts", responseParts);
            workingHistory.add(toolTurn);
        }

        commitHistory(workingHistory);
        return new ChatTurnResult(
                "Reached maximum tool-calling steps before receiving a final answer.",
                toolLogs,
                modified
        );
    }

    private void commitHistory(List<Map<String, Object>> updated) {
        conversationHistory.clear();
        conversationHistory.addAll(updated);
    }

    private static Map<String, Object> buildTextTurn(String role, String text) {
        Map<String, Object> turn = new LinkedHashMap<>();
        turn.put("role", role);
        turn.put("parts", List.of(Map.of("text", text)));
        return turn;
    }
}
