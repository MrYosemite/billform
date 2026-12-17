package gr.energy.billform.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.JsonValue;
import com.anthropic.core.ObjectMappers;
import com.anthropic.core.http.Headers;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.UnexpectedStatusCodeException;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.services.blocking.MessageService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

/** The SDK client is a mock that returns API responses in their wire format; no key or network needed. */
class AnthropicBillExtractorTest {

    private static final ObjectMapper SDK_JSON = ObjectMappers.jsonMapper();
    private static final ExtractionInstructions INSTRUCTIONS = ExtractionInstructions.fromClasspath();
    private static final List<PageImage> ONE_PAGE = List.of(page(1));
    private static final String ANSWER = """
            {"fullName":      {"value": "ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "confidence": "HIGH"},
             "streetAddress": {"value": "ΑΙΟΛΟΥ 8",         "confidence": "MEDIUM"},
             "postalCode":    {"value": null,               "confidence": "LOW"},
             "cityArea":      {"value": "ΑΘΗΝΑ",            "confidence": "HIGH"},
             "supplyNumber":  {"value": "1 23456789-01 2",  "confidence": "HIGH"}}
            """;

    private final AnthropicClient client = mock(AnthropicClient.class);
    private final MessageService messages = mock(MessageService.class);
    private final AnthropicBillExtractor extractor =
            new AnthropicBillExtractor(client, "claude-test-model", 4096, "low", INSTRUCTIONS);

    @BeforeEach
    void wireMockClient() {
        when(client.messages()).thenReturn(messages);
    }

    @Test
    void mapsTheAnswerModelAndTokensOfTheReply() {
        reply(response("end_turn", ANSWER));

        ExtractionResult result = extractor.extract(ONE_PAGE);

        assertThat(result.bill().fullName()).isEqualTo(ExtractedField.of("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", Confidence.HIGH));
        assertThat(result.bill().postalCode()).isEqualTo(ExtractedField.notFound());
        assertThat(result.bill().supplyNumber()).isEqualTo(ExtractedField.of("1 23456789-01 2", Confidence.HIGH));
        assertThat(result.model()).isEqualTo("claude-test-model-20990101");
        assertThat(result.tokenUsage()).isEqualTo(new TokenUsage(9876, 321));
        assertThat(result.metrics()).isEmpty();
    }

    @Test
    void sendsEachPageAsALabelledImageWithThePromptSchemaAndSettings() throws Exception {
        reply(response("end_turn", ANSWER));

        extractor.extract(List.of(page(1), page(2)));

        JsonNode body = sentRequestBody();
        assertThat(body.path("model").asText()).isEqualTo("claude-test-model");
        assertThat(body.path("max_tokens").asLong()).isEqualTo(4096);
        assertThat(body.path("system").asText()).isEqualTo(INSTRUCTIONS.systemPrompt());
        assertThat(body.at("/output_config/effort").asText()).isEqualTo("low");
        assertThat(body.at("/output_config/format/type").asText()).isEqualTo("json_schema");
        assertThat(body.at("/output_config/format/schema")).isEqualTo(SDK_JSON.readTree(INSTRUCTIONS.answerSchema()));

        JsonNode content = body.at("/messages/0/content");
        assertThat(content).hasSize(5);
        assertThat(content.get(0).path("text").asText()).isEqualTo("Page 1");
        assertThat(content.get(1).at("/source/media_type").asText()).isEqualTo("image/jpeg");
        assertThat(Base64.getDecoder().decode(content.get(1).at("/source/data").asText())).isEqualTo(page(1).bytes());
        assertThat(content.get(2).path("text").asText()).isEqualTo("Page 2");
        assertThat(content.get(3).path("type").asText()).isEqualTo("image");
        assertThat(content.get(4).path("text").asText()).isEqualTo("Fill in the five fields from this bill.");
    }

    @Test
    void refusalIsReportedWithoutRetry() {
        reply(response("refusal", ""));

        assertThatThrownBy(() -> extractor.extract(ONE_PAGE))
                .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isFalse())
                .hasMessageContaining("declined");
    }

    @Test
    void answerCutOffByTheTokenLimitIsReportedWithoutRetry() {
        reply(response("max_tokens", "{\"fullName\": {\"value\": \"ΔΗΜΗ"));

        assertThatThrownBy(() -> extractor.extract(ONE_PAGE))
                .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isFalse())
                .hasMessageContaining("cut off");
    }

    @Test
    void replyWithoutAnyTextIsReportedWithoutRetry() {
        reply(response("end_turn", ""));

        assertThatThrownBy(() -> extractor.extract(ONE_PAGE))
                .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isFalse());
    }

    @ParameterizedTest
    @ValueSource(ints = {408, 409, 429, 500, 529})
    void timeoutsRateLimitsAndServerErrorsAreRetryable(int status) {
        when(messages.create(any(MessageCreateParams.class))).thenThrow(httpError(status));

        assertThatThrownBy(() -> extractor.extract(ONE_PAGE))
                .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isTrue());
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 404, 413})
    void requestErrorsAreNotRetryable(int status) {
        when(messages.create(any(MessageCreateParams.class))).thenThrow(httpError(status));

        assertThatThrownBy(() -> extractor.extract(ONE_PAGE))
                .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isFalse())
                .hasMessageContaining("HTTP " + status);
    }

    @Test
    void networkFailureIsRetryable() {
        when(messages.create(any(MessageCreateParams.class))).thenThrow(new AnthropicIoException("read timed out"));

        assertThatThrownBy(() -> extractor.extract(ONE_PAGE))
                .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isTrue());
    }

    @Test
    void responseWithAMissingFieldIsReportedWithoutQuotingIt() {
        Map<String, Object> withoutUsage = new java.util.HashMap<>(responseBody("end_turn", ANSWER));
        withoutUsage.remove("usage");
        reply(SDK_JSON.convertValue(withoutUsage, Message.class));

        assertThatThrownBy(() -> extractor.extract(ONE_PAGE))
                .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isFalse())
                .hasMessageContaining("incomplete")
                .hasNoCause();
    }

    @Test
    void responseFieldOfTheWrongTypeIsNotQuotedInTheError() {
        Map<String, Object> badModel = new java.util.HashMap<>(responseBody("end_turn", ANSWER));
        badModel.put("usage", "ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ");
        reply(SDK_JSON.convertValue(badModel, Message.class));

        assertThatThrownBy(() -> extractor.extract(ONE_PAGE))
                .isInstanceOf(ExtractionException.class)
                .hasNoCause()
                .message().doesNotContain("ΔΗΜΗΤΡΙΟΥ");
    }

    @Test
    void noPagesIsAProgrammingError() {
        assertThatThrownBy(() -> extractor.extract(List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> extractor.extract(null)).isInstanceOf(NullPointerException.class).hasMessage("pages");
    }

    private void reply(Message message) {
        when(messages.create(any(MessageCreateParams.class))).thenReturn(message);
    }

    private JsonNode sentRequestBody() {
        ArgumentCaptor<MessageCreateParams> request = ArgumentCaptor.forClass(MessageCreateParams.class);
        verify(messages).create(request.capture());
        return SDK_JSON.valueToTree(request.getValue()._body());
    }

    /** A Messages API response as it arrives on the wire, with the empty thinking block Opus 5.5 sends first. */
    private static Message response(String stopReason, String answerText) {
        return SDK_JSON.convertValue(responseBody(stopReason, answerText), Message.class);
    }

    private static Map<String, Object> responseBody(String stopReason, String answerText) {
        return Map.of(
                "id", "msg_test",
                "type", "message",
                "role", "assistant",
                "model", "claude-test-model-20990101",
                "content", List.of(
                        Map.of("type", "thinking", "thinking", "", "signature", "sig"),
                        Map.of("type", "text", "text", answerText)),
                "stop_reason", stopReason,
                "usage", Map.of("input_tokens", 9876, "output_tokens", 321));
    }

    private static UnexpectedStatusCodeException httpError(int status) {
        return UnexpectedStatusCodeException.builder()
                .statusCode(status)
                .headers(Headers.builder().build())
                .body(JsonValue.from(Map.of()))
                .build();
    }

    private static PageImage page(int number) {
        return new PageImage(number, ImageFormat.JPEG, new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) number}, 10, 14);
    }
}
