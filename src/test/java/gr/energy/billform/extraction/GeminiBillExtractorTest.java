package gr.energy.billform.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import gr.energy.billform.application.ExtractionException;
import gr.energy.billform.domain.Confidence;
import gr.energy.billform.domain.ExtractedField;
import gr.energy.billform.domain.ExtractionResult;
import gr.energy.billform.domain.ImageFormat;
import gr.energy.billform.domain.PageImage;
import gr.energy.billform.domain.TokenUsage;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The real SDK talks to a fake Gemini API on the loopback address; no key or network needed. */
class GeminiBillExtractorTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final ExtractionInstructions INSTRUCTIONS = ExtractionInstructions.fromClasspath();
    private static final List<PageImage> ONE_PAGE = List.of(page(1));
    private static final int OK = 200;
    private static final String ANSWER = """
            {"fullName":      {"value": "ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "confidence": "HIGH"},
             "streetAddress": {"value": "ΑΙΟΛΟΥ 8",         "confidence": "MEDIUM"},
             "postalCode":    {"value": null,               "confidence": "LOW"},
             "cityArea":      {"value": "ΑΘΗΝΑ",            "confidence": "HIGH"},
             "supplyNumber":  {"value": "1 23456789-01 2",  "confidence": "HIGH"}}
            """;

    private final FakeGeminiServer server = new FakeGeminiServer();
    private final GeminiBillExtractor extractor =
            new GeminiBillExtractor(server.client(), "gemini-test-model", 4096, "low", INSTRUCTIONS);

    @AfterEach
    void stopServer() {
        server.close();
    }

    @Test
    void mapsTheAnswerModelAndTokensOfTheReply() {
        server.reply(OK, response("STOP", ANSWER));

        ExtractionResult result = extractor.extract(ONE_PAGE);

        assertThat(result.bill().fullName()).isEqualTo(ExtractedField.of("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", Confidence.HIGH));
        assertThat(result.bill().postalCode()).isEqualTo(ExtractedField.notFound());
        assertThat(result.bill().supplyNumber()).isEqualTo(ExtractedField.of("1 23456789-01 2", Confidence.HIGH));
        assertThat(result.model()).isEqualTo("gemini-test-model-001");
        // Thinking is billed as output: 321 answer tokens + 1000 thinking tokens.
        assertThat(result.tokenUsage()).isEqualTo(new TokenUsage(9876, 1321));
        assertThat(result.metrics()).isEmpty();
    }

    @Test
    void sendsEachPageAsALabelledImageWithThePromptSchemaAndSettings() throws Exception {
        server.reply(OK, response("STOP", ANSWER));

        extractor.extract(List.of(page(1), page(2)));

        assertThat(server.lastPath()).endsWith("/models/gemini-test-model:generateContent");
        assertThat(server.lastApiKey()).isEqualTo("test-key-not-used");
        JsonNode body = JSON.readTree(server.lastRequestBody());
        assertThat(body.at("/systemInstruction/parts/0/text").asText()).isEqualTo(INSTRUCTIONS.systemPrompt());
        assertThat(body.at("/generationConfig/maxOutputTokens").asLong()).isEqualTo(4096);
        assertThat(body.at("/generationConfig/thinkingConfig/thinkingLevel").asText()).isEqualTo("LOW");
        assertThat(body.at("/generationConfig/responseMimeType").asText()).isEqualTo("application/json");
        assertThat(body.at("/generationConfig/responseJsonSchema")).isEqualTo(JSON.readTree(INSTRUCTIONS.answerSchema()));

        assertThat(body.path("contents")).hasSize(1);
        assertThat(body.at("/contents/0/role").asText()).isEqualTo("user");
        JsonNode parts = body.at("/contents/0/parts");
        assertThat(parts).hasSize(5);
        assertThat(parts.get(0).path("text").asText()).isEqualTo("Page 1");
        assertThat(parts.get(1).at("/inlineData/mimeType").asText()).isEqualTo("image/jpeg");
        assertThat(Base64.getDecoder().decode(parts.get(1).at("/inlineData/data").asText())).isEqualTo(page(1).bytes());
        assertThat(parts.get(2).path("text").asText()).isEqualTo("Page 2");
        assertThat(Base64.getDecoder().decode(parts.get(3).at("/inlineData/data").asText())).isEqualTo(page(2).bytes());
        assertThat(parts.get(4).path("text").asText()).isEqualTo("Fill in the five fields from this bill.");
    }

    @Test
    void withoutAModelVersionTheRequestedModelIsReported() throws Exception {
        Map<String, Object> body = responseBody("STOP", ANSWER);
        body.remove("modelVersion");
        server.reply(OK, JSON.writeValueAsString(body));

        assertThat(extractor.extract(ONE_PAGE).model()).isEqualTo("gemini-test-model");
    }

    @Test
    void blockedRequestIsReportedWithoutRetry() {
        server.reply(OK, """
                {"promptFeedback": {"blockReason": "PROHIBITED_CONTENT"},
                 "usageMetadata": {"promptTokenCount": 9876}}""");

        assertThatThrownBy(() -> extractor.extract(ONE_PAGE))
                .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isFalse())
                .hasMessageContaining("declined");
    }

    @Test
    void answerCutOffByTheTokenLimitIsReportedWithoutRetry() {
        server.reply(OK, response("MAX_TOKENS", "{\"fullName\": {\"value\": \"ΔΗΜΗ"));

        assertThatThrownBy(() -> extractor.extract(ONE_PAGE))
                .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isFalse())
                .hasMessageContaining("cut off");
    }

    @ParameterizedTest
    @ValueSource(strings = {"SAFETY", "RECITATION", "OTHER", "A_REASON_ADDED_LATER"})
    void anyOtherStopIsReportedWithItsReasonWithoutRetry(String reason) {
        server.reply(OK, response(reason, ANSWER));

        assertThatThrownBy(() -> extractor.extract(ONE_PAGE))
                .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isFalse())
                .hasMessage("The model stopped without an answer (" + reason + ").");
    }

    @Test
    void replyWithoutAnyTextIsReportedWithoutRetry() {
        server.reply(OK, response("STOP", ""));

        assertThatThrownBy(() -> extractor.extract(ONE_PAGE))
                .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isFalse())
                .hasMessage("The model returned no answer.");
    }

    @Test
    void replyWithoutCandidatesIsReportedWithoutRetry() {
        server.reply(OK, "{\"usageMetadata\": {\"promptTokenCount\": 9876}}");

        assertThatThrownBy(() -> extractor.extract(ONE_PAGE))
                .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isFalse())
                .hasMessage("The model returned no answer.");
    }

    @ParameterizedTest
    @ValueSource(ints = {408, 409, 429, 500, 503})
    void timeoutsRateLimitsAndServerErrorsAreRetryable(int status) {
        server.reply(status, error(status));

        assertThatThrownBy(() -> extractor.extract(ONE_PAGE))
                .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isTrue())
                .hasMessageContaining("HTTP " + status);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        // The wording of the free tier's 429, and the quota and metric names Google uses for daily limits.
        "Quota exceeded for metric: generate_content_free_tier_requests, limit: 20, description: Generate content requests per day limit exceeded on Free Tier",
        "Quota exceeded for quota id: GenerateRequestsPerDayPerProjectPerModel-FreeTier",
        "Quota exceeded for metric: generativelanguage.googleapis.com/generate_requests_per_model_per_day"})
    void aUsedUpDailyQuotaFailsAtOnceWithAClearMessage(String quotaMessage) {
        server.reply(429, quotaError(quotaMessage));

        assertThatThrownBy(() -> extractor.extract(ONE_PAGE))
                .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isFalse())
                .hasMessage("The model service has used up its quota for today. Fill in the form by hand, or try again tomorrow.");
    }

    @Test
    void aPerMinuteRateLimitIsRetryable() {
        server.reply(429, quotaError("Quota exceeded for metric: generate_content_free_tier_requests, limit: 5, description: requests per minute"));

        assertThatThrownBy(() -> extractor.extract(ONE_PAGE))
                .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isTrue())
                .hasMessageContaining("HTTP 429");
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 404, 413})
    void requestErrorsAreNotRetryable(int status) {
        server.reply(status, error(status));

        assertThatThrownBy(() -> extractor.extract(ONE_PAGE))
                .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isFalse())
                .hasMessageContaining("HTTP " + status);
    }

    @Test
    void unreachableServiceIsRetryable() {
        String url = server.url();
        server.close();
        Client nobodyListening = Client.builder()
                .apiKey("test-key-not-used")
                .vertexAI(false)
                .httpOptions(HttpOptions.builder().baseUrl(url).retryOptions(HttpRetryOptions.builder().attempts(1)).build())
                .build();
        GeminiBillExtractor unreachable = new GeminiBillExtractor(nobodyListening, "gemini-test-model", 4096, "low", INSTRUCTIONS);

        assertThatThrownBy(() -> unreachable.extract(ONE_PAGE))
                .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isTrue())
                .hasMessage("The model service could not be reached.");
    }

    @Test
    void responseWithoutTokenCountsIsReportedAsIncomplete() throws Exception {
        Map<String, Object> body = responseBody("STOP", ANSWER);
        body.remove("usageMetadata");
        server.reply(OK, JSON.writeValueAsString(body));

        assertThatThrownBy(() -> extractor.extract(ONE_PAGE))
                .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isFalse())
                .hasMessageContaining("incomplete")
                .hasNoCause();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"usageMetadata\": {\"promptTokenCount\": \"ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ\"}}",
        "ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ is not JSON"})
    void unreadableResponseIsNotQuotedInTheError(String body) {
        server.reply(OK, body);

        assertThatThrownBy(() -> extractor.extract(ONE_PAGE))
                .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isFalse())
                .hasNoCause()
                .message().contains("incomplete").doesNotContain("ΔΗΜΗΤΡΙΟΥ");
    }

    @Test
    void anEffortLevelGeminiLacksIsRejectedWhenTheAdapterIsBuilt() {
        assertThatThrownBy(() -> new GeminiBillExtractor(server.client(), "gemini-test-model", 4096, "max", INSTRUCTIONS))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no thinking level 'max'");
    }

    @Test
    void noPagesIsAProgrammingError() {
        assertThatThrownBy(() -> extractor.extract(List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> extractor.extract(null)).isInstanceOf(NullPointerException.class).hasMessage("pages");
        assertThat(server.requestCount()).isZero();
    }

    /** A generateContent response as it arrives on the wire, with a thought summary before the answer. */
    private static String response(String finishReason, String answerText) {
        try {
            return JSON.writeValueAsString(responseBody(finishReason, answerText));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static Map<String, Object> responseBody(String finishReason, String answerText) {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("candidates", List.of(Map.of(
                "content", Map.of("role", "model", "parts", List.of(
                        Map.of("text", "Reading the supply address first.", "thought", true),
                        Map.of("text", answerText))),
                "finishReason", finishReason)));
        body.put("usageMetadata", Map.of(
                "promptTokenCount", 9876,
                "candidatesTokenCount", 321,
                "thoughtsTokenCount", 1000,
                "totalTokenCount", 11197));
        body.put("modelVersion", "gemini-test-model-001");
        return body;
    }

    private static String quotaError(String message) {
        return "{\"error\": {\"code\": 429, \"message\": \"" + message + "\", \"status\": \"RESOURCE_EXHAUSTED\"}}";
    }

    private static String error(int status) {
        return "{\"error\": {\"code\": " + status + ", \"message\": \"test\", \"status\": \"TEST\"}}";
    }

    private static PageImage page(int number) {
        return new PageImage(number, ImageFormat.JPEG, new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) number}, 10, 14);
    }
}
