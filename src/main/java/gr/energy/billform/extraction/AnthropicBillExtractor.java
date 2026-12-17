package gr.energy.billform.extraction;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.JsonValue;
import com.anthropic.core.ObjectMappers;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicInvalidDataException;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicRetryableException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.models.messages.Base64ImageSource;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.ImageBlockParam;
import com.anthropic.models.messages.JsonOutputFormat;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlock;
import com.anthropic.models.messages.TextBlockParam;
import com.fasterxml.jackson.core.JsonProcessingException;
import gr.energy.billform.application.BillExtractor;
import gr.energy.billform.application.ExtractionException;
import gr.energy.billform.application.ExtractionFailure;
import gr.energy.billform.domain.ExtractionResult;
import gr.energy.billform.domain.PageImage;
import gr.energy.billform.domain.TokenUsage;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Adapts Anthropic's Messages API to the {@link BillExtractor} port. It sends the page images with the
 * shared instructions, asks for an answer that must match the answer schema (structured output), and
 * turns the reply, or any SDK error, into the port's own types, so no SDK class leaks past this class.
 */
public final class AnthropicBillExtractor implements BillExtractor {

    private static final Logger log = LoggerFactory.getLogger(AnthropicBillExtractor.class);

    private final AnthropicClient client;
    private final String model;
    private final long maxTokens;
    private final String systemPrompt;
    private final OutputConfig outputConfig;

    /**
     * @param model     the model id, such as {@code claude-opus-5-5}
     * @param maxTokens upper limit on the reply, thinking included
     * @param effort    the API's effort level: {@code low}, {@code medium}, {@code high}, {@code xhigh} or {@code max}
     * @throws IllegalArgumentException if Claude has no such effort level (it has no {@code minimal})
     */
    public AnthropicBillExtractor(
            AnthropicClient client, String model, long maxTokens, String effort, ExtractionInstructions instructions) {
        this.client = Objects.requireNonNull(client, "client");
        this.model = Objects.requireNonNull(model, "model");
        this.maxTokens = maxTokens;
        this.systemPrompt = instructions.systemPrompt();
        this.outputConfig = OutputConfig.builder()
                .effort(effortLevel(effort))
                .format(JsonOutputFormat.builder().schema(schema(instructions.answerSchema())).build())
                .build();
    }

    private static OutputConfig.Effort effortLevel(String effort) {
        OutputConfig.Effort level = OutputConfig.Effort.of(effort);
        if (level.value() == OutputConfig.Effort.Value._UNKNOWN) {
            throw new IllegalArgumentException(
                    "Claude has no effort level '" + effort + "'; use low, medium, high, xhigh or max");
        }
        return level;
    }

    @Override
    public ExtractionResult extract(List<PageImage> pages) {
        Objects.requireNonNull(pages, "pages");
        if (pages.isEmpty()) {
            throw new IllegalArgumentException("At least one page is needed");
        }
        Message message = send(request(pages));
        try {
            return toResult(message);
        } catch (AnthropicInvalidDataException e) {
            // The SDK checks response fields only when they are read, and its message quotes the value it
            // received, which can be text from the bill: log the type only and keep the exception out.
            log.warn("Anthropic API response was missing or had malformed fields");
            throw new ExtractionException(ExtractionFailure.ANSWER_UNUSABLE, "The model service sent an incomplete answer.", false, null);
        }
    }

    private static ExtractionResult toResult(Message message) {
        ModelAnswer answer = ModelAnswer.parse(answerText(message));
        TokenUsage tokens = new TokenUsage(message.usage().inputTokens(), message.usage().outputTokens());
        return ExtractionResult.unmetered(answer.toExtractedBill(), message.model().asString(), tokens);
    }

    private MessageCreateParams request(List<PageImage> pages) {
        List<ContentBlockParam> content = new ArrayList<>();
        for (PageImage page : pages) {
            content.add(text(ExtractionInstructions.pageLabel(page)));
            content.add(image(page));
        }
        content.add(text(ExtractionInstructions.TASK));
        return MessageCreateParams.builder()
                .model(model)
                .maxTokens(maxTokens)
                .system(systemPrompt)
                .outputConfig(outputConfig)
                .addUserMessageOfContentBlockParams(content)
                .build();
    }

    private Message send(MessageCreateParams params) {
        try {
            return client.messages().create(params);
        } catch (AnthropicServiceException e) {
            int status = e.statusCode();
            log.warn("Anthropic API answered HTTP {}", status);
            throw new ExtractionException(ExtractionFailure.UNAVAILABLE, "The model service returned an error (HTTP " + status + ").", RetryableStatus.isRetryable(status), e);
        } catch (AnthropicIoException | AnthropicRetryableException e) {
            log.warn("Anthropic API could not be reached ({})", e.getClass().getSimpleName());
            throw new ExtractionException(ExtractionFailure.UNAVAILABLE, "The model service could not be reached.", true, e);
        } catch (AnthropicException e) {
            log.warn("Anthropic SDK failed ({})", e.getClass().getSimpleName());
            throw new ExtractionException(ExtractionFailure.UNAVAILABLE, "The model call failed.", false, e);
        }
    }

    private static String answerText(Message message) {
        StopReason stopReason = message.stopReason().orElse(null);
        if (StopReason.REFUSAL.equals(stopReason)) {
            throw new ExtractionException(ExtractionFailure.DECLINED, "The model declined to read this document.", false, null);
        }
        if (StopReason.MAX_TOKENS.equals(stopReason)) {
            throw new ExtractionException(ExtractionFailure.ANSWER_UNUSABLE, "The model's answer was cut off before it was complete.", false, null);
        }
        String text = message.content().stream()
                .flatMap(block -> block.text().stream())
                .map(TextBlock::text)
                .collect(Collectors.joining());
        if (text.isBlank()) {
            throw new ExtractionException(ExtractionFailure.ANSWER_UNUSABLE, "The model returned no answer.", false, null);
        }
        return text;
    }

    private static ContentBlockParam text(String text) {
        return ContentBlockParam.ofText(TextBlockParam.builder().text(text).build());
    }

    private static ContentBlockParam image(PageImage page) {
        return ContentBlockParam.ofImage(ImageBlockParam.builder()
                .source(Base64ImageSource.builder()
                        .mediaType(Base64ImageSource.MediaType.of(page.format().mediaType()))
                        .data(Base64.getEncoder().encodeToString(page.bytes()))
                        .build())
                .build());
    }

    private static JsonOutputFormat.Schema schema(String json) {
        JsonOutputFormat.Schema.Builder builder = JsonOutputFormat.Schema.builder();
        try {
            ObjectMappers.jsonMapper().readTree(json).properties()
                    .forEach(entry -> builder.putAdditionalProperty(entry.getKey(), JsonValue.fromJsonNode(entry.getValue())));
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("The answer schema is not valid JSON", e);
        }
        return builder.build();
    }
}
