package agent;

import agent.controller.AgentController;
import agent.controller.AgentController.ChatTurnResult;
import agent.gemini.GeminiClient;
import agent.gemini.GeminiClient.HttpResult;
import agent.model.Assignment;
import agent.tools.PendingAssignmentsTool;
import agent.tools.ProductivityCalculator;
import agent.tools.ProductivityCalculator.CalculationResult;
import agent.util.EnvLoader;
import agent.util.JsonUtil;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Pure-Java unit and integration test suite for AI-Java-Agent-KULAC.
 * Run with assertions enabled ({@code java -ea}).
 */
public class ProjectTests {

    public static void main(String[] args) throws Exception {
        testProductivityCalculator();
        testJsonUtilRoundTrip();
        testEnvLoader();
        testPendingAssignmentsToolAndPersistence();
        testAgentControllerOfflineMode();
        testAgentControllerToolCallingLoop();

        System.out.println("ALL TESTS PASSED SUCCESSFULLY.");
    }

    private static void testProductivityCalculator() {
        CalculationResult r80 = ProductivityCalculator.calculateFromPercent(8.0, 80.0);
        assertClose(10.0, r80.actualHoursRequired(), "8h at 80% should equal 10h");
        assertClose(0.8, r80.productivityRatio(), "80% ratio should equal 0.8");

        CalculationResult r50 = ProductivityCalculator.calculateFromPercent(6.0, 50.0);
        assertClose(12.0, r50.actualHoursRequired(), "6h at 50% should equal 12h");

        CalculationResult r125 = ProductivityCalculator.calculateFromPercent(10.0, 125.0);
        assertClose(8.0, r125.actualHoursRequired(), "10h at 125% should equal 8h");

        CalculationResult ratioResult = ProductivityCalculator.calculateFromRatio(8.0, 0.80);
        assertClose(10.0, ratioResult.actualHoursRequired(), "Ratio 0.80 should equal 10h");

        assertThrowsIllegalArg(() -> ProductivityCalculator.calculateFromPercent(8.0, 0.0), "0% productivity");
        assertThrowsIllegalArg(() -> ProductivityCalculator.calculateFromPercent(8.0, -25.0), "Negative productivity");
        assertThrowsIllegalArg(() -> ProductivityCalculator.calculateFromPercent(-1.0, 80.0), "Negative task hours");
        assertThrowsIllegalArg(() -> ProductivityCalculator.calculateFromPercent(Double.NaN, 80.0), "NaN task hours");
    }

    @SuppressWarnings("unchecked")
    private static void testJsonUtilRoundTrip() {
        Map<String, Object> input = Map.of(
                "text", "Hello \"COP1800C\"\nLine 2",
                "count", 3,
                "active", true,
                "items", List.of(1, 2.5, "ok")
        );
        String json = JsonUtil.stringify(input);
        Map<String, Object> parsed = JsonUtil.parseObject(json);

        assertEquals("Hello \"COP1800C\"\nLine 2", parsed.get("text"), "Escaped string round-trip");
        assertEquals(3, ((Number) parsed.get("count")).intValue(), "Integer round-trip");
        assertEquals(Boolean.TRUE, parsed.get("active"), "Boolean round-trip");
        List<Object> items = (List<Object>) parsed.get("items");
        assertEquals(3, items.size(), "Array size");
        assertClose(2.5, ((Number) items.get(1)).doubleValue(), "Decimal round-trip");
    }

    private static void testEnvLoader() throws Exception {
        Path tempEnv = Files.createTempFile("kulac-env-", ".env");
        try {
            Files.writeString(
                    tempEnv,
                    "# Comment line\nGEMINI_API_KEY=\"test-key-123\"\nGEMINI_MODEL=gemini-2.5-flash\n",
                    StandardCharsets.UTF_8
            );
            EnvLoader loader = EnvLoader.load(tempEnv);
            assertEquals("test-key-123", loader.get("GEMINI_API_KEY", ""), "Quoted .env key");
            assertEquals("gemini-2.5-flash", loader.get("GEMINI_MODEL", ""), "Model value");
            assertEquals("fallback", loader.get("MISSING_VAR", "fallback"), "Default fallback");
        } finally {
            Files.deleteIfExists(tempEnv);
        }
    }

    private static void testPendingAssignmentsToolAndPersistence() throws Exception {
        Path tempDir = Files.createTempDirectory("kulac-store-");
        Path storeFile = tempDir.resolve("assignments.json");
        try {
            PendingAssignmentsTool tool = new PendingAssignmentsTool(storeFile);
            assertEquals(3, tool.getPendingAssignments().size(), "Initial seeded pending count");

            // Total seeded hours: 4.0 + 6.0 + 2.5 = 12.5h -> at 50% productivity = 25.0h
            Map<String, Object> workload50 = tool.calculatePendingWorkload(50.0);
            assertClose(12.5, ((Number) workload50.get("totalTaskHours")).doubleValue(), "Total base hours");
            assertClose(25.0, ((Number) workload50.get("totalActualHoursRequired")).doubleValue(), "Total actual hours @ 50%");

            Assignment added = tool.addAssignment("COP1800C", "Final Report", 2.0, "2026-12-15");
            assertEquals("ASG-4", added.getId(), "Sequential ID generation");

            // Completing ASG-1 (4.0h) leaves: 6.0 + 2.5 + 2.0 = 10.5h pending
            boolean marked = tool.markCompleted("ASG-1");
            assertEquals(true, marked, "Mark completed should succeed");

            // Reload from disk into a fresh tool instance to verify JSON persistence.
            PendingAssignmentsTool reloaded = new PendingAssignmentsTool(storeFile);
            assertEquals(4, reloaded.getAllAssignments().size(), "Persisted total assignments");
            assertEquals(3, reloaded.getPendingAssignments().size(), "Persisted pending count");

            Map<String, Object> workload100 = reloaded.calculatePendingWorkload(100.0);
            assertClose(10.5, ((Number) workload100.get("totalActualHoursRequired")).doubleValue(), "Reloaded pending hours @ 100%");

            Map<String, Object> toolResult = reloaded.executeTool(
                    "calculate_task_hours",
                    Map.of("taskHours", 8, "productivityPercentage", 80)
            );
            assertClose(10.0, ((Number) toolResult.get("actualHoursRequired")).doubleValue(), "Tool calculation result");

            Map<String, Object> unknown = reloaded.executeTool("does_not_exist", Map.of());
            assertEquals(true, unknown.containsKey("error"), "Unknown tool returns error");
        } finally {
            Files.deleteIfExists(storeFile);
            Files.deleteIfExists(tempDir);
        }
    }

    private static void testAgentControllerOfflineMode() throws Exception {
        Path tempDir = Files.createTempDirectory("kulac-offline-");
        Path storeFile = tempDir.resolve("assignments.json");
        try {
            PendingAssignmentsTool tool = new PendingAssignmentsTool(storeFile);
            GeminiClient offlineClient = new GeminiClient("your_key_here", "gemini-2.5-flash");
            AgentController controller = new AgentController(tool, offlineClient);

            assertEquals(false, controller.isAiConfigured(), "Placeholder key should be offline");
            ChatTurnResult res = controller.sendUserMessage("Calculate my workload");
            assertEquals(true, res.reply().contains("Offline Mode"), "Offline message returned");
        } finally {
            Files.deleteIfExists(storeFile);
            Files.deleteIfExists(tempDir);
        }
    }

    private static void testAgentControllerToolCallingLoop() throws Exception {
        Path tempDir = Files.createTempDirectory("kulac-agent-");
        Path storeFile = tempDir.resolve("assignments.json");
        try {
            PendingAssignmentsTool tool = new PendingAssignmentsTool(storeFile);
            AtomicInteger callCount = new AtomicInteger(0);

            GeminiClient mockedClient = new GeminiClient(
                    "fake-test-key",
                    "gemini-2.5-flash",
                    "https://mock.local",
                    (url, apiKey, jsonBody) -> {
                        int step = callCount.incrementAndGet();
                        if (step == 1) {
                            // First turn: Gemini requests calculate_task_hours tool.
                            String toolCallJson = """
                                    {
                                      "candidates": [
                                        {
                                          "content": {
                                            "role": "model",
                                            "parts": [
                                              {
                                                "functionCall": {
                                                  "name": "calculate_task_hours",
                                                  "args": {
                                                    "taskHours": 8,
                                                    "productivityPercentage": 80
                                                  }
                                                }
                                              }
                                            ]
                                          }
                                        }
                                      ]
                                    }
                                    """;
                            return new HttpResult(200, toolCallJson);
                        }

                        // Verify that the controller sent the functionResponse back to Gemini.
                        if (!jsonBody.contains("\"actualHoursRequired\":10.0")) {
                            throw new AssertionError("Expected tool result 10.0 in second request: " + jsonBody);
                        }

                        String finalAnswerJson = """
                                {
                                  "candidates": [
                                    {
                                      "content": {
                                        "role": "model",
                                        "parts": [
                                          {
                                            "text": "You will need 10.0 actual hours at 80% productivity."
                                          }
                                        ]
                                      }
                                    }
                                  ]
                                }
                                """;
                        return new HttpResult(200, finalAnswerJson);
                    }
            );

            AgentController controller = new AgentController(tool, mockedClient);
            ChatTurnResult result = controller.sendUserMessage("How long for an 8h task at 80%?");

            assertEquals(2, callCount.get(), "Should complete in 2 Gemini round-trips");
            assertEquals(1, result.toolLogs().size(), "One tool call logged");
            assertEquals(false, result.assignmentsModified(), "Calculation should not mutate assignments");
            assertEquals("You will need 10.0 actual hours at 80% productivity.", result.reply(), "Final reply text");
        } finally {
            Files.deleteIfExists(storeFile);
            Files.deleteIfExists(tempDir);
        }
    }

    private static void assertClose(double expected, double actual, String message) {
        if (Math.abs(expected - actual) > 1e-6) {
            throw new AssertionError(message + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }

    private static void assertEquals(Object expected, Object actual, String message) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(message + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }

    private static void assertThrowsIllegalArg(Runnable action, String label) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Expected IllegalArgumentException for: " + label);
    }
}
