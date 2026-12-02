package agent.gemini;

import agent.util.JsonUtil;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-JDK HTTP client for the Google Gemini {@code generateContent} REST API,
 * supporting system instructions, multi-turn conversation history, and Function Calling.
 */
public class GeminiClient {

    private static final String DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com/v1beta";
    private static final String DEFAULT_MODEL = "gemini-2.5-flash";

    /**
     * Abstraction over HTTP POST execution to allow deterministic offline testing.
     */
    @FunctionalInterface
    public interface HttpTransport {
        HttpResult postJson(String url, String apiKey, String jsonBody) throws IOException, InterruptedException;
    }

    /**
     * Simple HTTP response container.
     */
    public record HttpResult(int statusCode, String body) {
    }

    /**
     * Parsed representation of a single Gemini function call request.
     */
    public record FunctionCallRequest(String name, Map<String, Object> args) {
    }

    /**
     * Parsed Gemini model turn containing the raw {@code content} object (for lossless
     * history replay), any extracted function calls, and concatenated text output.
     */
    public record ModelResponse(
            Map<String, Object> rawContent,
            List<FunctionCallRequest> functionCalls,
            String text
    ) {
        public boolean hasFunctionCalls() {
            return !functionCalls.isEmpty();
        }
    }

    private final String apiKey;
    private final String model;
    private final String baseUrl;
    private final HttpTransport transport;

    /**
     * Creates a live {@link GeminiClient} backed by {@link HttpClient}.
     *
     * @param apiKey Gemini API key (may be blank if running in offline mode).
     * @param model  Gemini model ID (falls back to {@code gemini-2.5-flash} if blank).
     */
    public GeminiClient(String apiKey, String model) {
        this(apiKey, model, DEFAULT_BASE_URL, createDefaultTransport());
    }

    /**
     * Creates a {@link GeminiClient} with an injectable transport for testing.
     */
    public GeminiClient(String apiKey, String model, String baseUrl, HttpTransport transport) {
        this.apiKey = (apiKey == null) ? "" : apiKey.trim();
        this.model = (model == null || model.isBlank()) ? DEFAULT_MODEL : model.trim();
        this.baseUrl = (baseUrl == null || baseUrl.isBlank()) ? DEFAULT_BASE_URL : baseUrl.trim();
        this.transport = transport;
    }

    /**
     * Returns {@code true} if a usable API key appears to be configured.
     */
    public boolean isConfigured() {
        return !apiKey.isBlank() && !"your_key_here".equalsIgnoreCase(apiKey);
    }

    public String getModel() {
        return model;
    }

    /**
     * Sends a conversation history and tool declarations to Gemini {@code generateContent}.
     *
     * @param systemInstruction  System prompt guiding agent behavior.
     * @param contents           Ordered conversation turns ({@code user} / {@code model}).
     * @param toolDeclarations   Function declarations exposed to the model.
     * @return Parsed {@link ModelResponse}.
     * @throws IOException          if network or API error occurs.
     * @throws InterruptedException if the HTTP call is interrupted.
     */
    public ModelResponse generateContent(
            String systemInstruction,
            List<Map<String, Object>> contents,
            List<Map<String, Object>> toolDeclarations
    ) throws IOException, InterruptedException {
        if (!isConfigured()) {
            throw new IllegalStateException(
                    "GEMINI_API_KEY is not configured. Set a valid key in .env to enable AI chat."
            );
        }

        Map<String, Object> payload = new LinkedHashMap<>();

        if (systemInstruction != null && !systemInstruction.isBlank()) {
            Map<String, Object> sysPart = Map.of("text", systemInstruction);
            payload.put("systemInstruction", Map.of("parts", List.of(sysPart)));
        }

        payload.put("contents", contents);

        if (toolDeclarations != null && !toolDeclarations.isEmpty()) {
            payload.put("tools", List.of(Map.of("functionDeclarations", toolDeclarations)));
        }

        String endpoint = baseUrl + "/models/" + model + ":generateContent";
        String requestJson = JsonUtil.stringify(payload);
        HttpResult response = transport.postJson(endpoint, apiKey, requestJson);

        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException(extractApiErrorMessage(response.statusCode(), response.body()));
        }

        return parseResponse(response.body());
    }

    @SuppressWarnings("unchecked")
    private ModelResponse parseResponse(String responseBody) throws IOException {
        Map<String, Object> root = JsonUtil.parseObject(responseBody);
        Object candidatesObj = root.get("candidates");
        if (!(candidatesObj instanceof List<?> candidates) || candidates.isEmpty()) {
            throw new IOException("Gemini API returned no candidates.");
        }

        Map<String, Object> firstCandidate = (Map<String, Object>) candidates.get(0);
        Object contentObj = firstCandidate.get("content");
        if (!(contentObj instanceof Map<?, ?>)) {
            throw new IOException("Gemini candidate is missing content.");
        }

        Map<String, Object> rawContent = (Map<String, Object>) contentObj;
        Object partsObj = rawContent.get("parts");
        List<FunctionCallRequest> calls = new ArrayList<>();
        StringBuilder textBuilder = new StringBuilder();

        if (partsObj instanceof List<?> parts) {
            for (Object partItem : parts) {
                if (!(partItem instanceof Map<?, ?> partMap)) {
                    continue;
                }

                // Skip internal reasoning/thought parts if returned by thinking-capable models.
                if (Boolean.TRUE.equals(partMap.get("thought"))) {
                    continue;
                }

                Object fnObj = partMap.get("functionCall");
                if (fnObj instanceof Map<?, ?> fnMap) {
                    String fnName = String.valueOf(fnMap.get("name"));
                    Object argsObj = fnMap.get("args");
                    Map<String, Object> args = (argsObj instanceof Map<?, ?>)
                            ? (Map<String, Object>) argsObj
                            : Map.of();
                    calls.add(new FunctionCallRequest(fnName, args));
                }

                Object textObj = partMap.get("text");
                if (textObj instanceof String textPart && !textPart.isEmpty()) {
                    if (!textBuilder.isEmpty()) {
                        textBuilder.append('\n');
                    }
                    textBuilder.append(textPart);
                }
            }
        }

        return new ModelResponse(rawContent, calls, textBuilder.toString().trim());
    }

    @SuppressWarnings("unchecked")
    private static String extractApiErrorMessage(int statusCode, String body) {
        try {
            Map<String, Object> errRoot = JsonUtil.parseObject(body);
            Object errObj = errRoot.get("error");
            if (errObj instanceof Map<?, ?> errMap) {
                Object msg = ((Map<String, Object>) errMap).get("message");
                if (msg != null) {
                    return "Gemini API error (" + statusCode + "): " + msg;
                }
            }
        } catch (Exception ignored) {
            // Fall back to raw status summary if body is not JSON.
        }
        return "Gemini API request failed with HTTP status " + statusCode + ".";
    }

    private static HttpTransport createDefaultTransport() {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();

        return (url, key, jsonBody) -> {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(45))
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .header("x-goog-api-key", key)
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                    .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            return new HttpResult(response.statusCode(), response.body());
        };
    }
}
