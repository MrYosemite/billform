package gr.energy.billform.extraction;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.genai.Client;
import com.google.genai.errors.ApiException;
import com.google.genai.errors.GenAiIOException;
import com.google.genai.types.Candidate;
import com.google.genai.types.Content;
import com.google.genai.types.FinishReason;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.GenerateContentResponse;
import com.google.genai.types.GenerateContentResponsePromptFeedback;
import com.google.genai.types.GenerateContentResponseUsageMetadata;
import com.google.genai.types.Part;
import com.google.genai.types.ThinkingConfig;
import com.google.genai.types.ThinkingLevel;
import gr.energy.billform.application.BillExtractor;
import gr.energy.billform.application.ExtractionException;
import gr.energy.billform.application.ExtractionFailure;
import gr.energy.billform.domain.ExtractionResult;
import gr.energy.billform.domain.PageImage;
import gr.energy.billform.domain.TokenUsage;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Adapts Google's Gemini API to the {@link BillExtractor} port. It sends the same page images,
 * instructions and answer schema as the Anthropic adapter, and turns the reply, or any SDK error, into the
 * port's own types, so no SDK class leaks past this class.
 */
public final class GeminiBillExtractor implements BillExtractor {

    private static final Logger log = LoggerFactory.getLogger(GeminiBillExtractor.class);

    private static final String JSON = "application/json";
    private static final String USER_ROLE = "user";
    private static final String INCOMPLETE_ANSWER = "The model service sent an incomplete answer.";
    private static final int TOO_MANY_REQUESTS = 429;
    // How Google names a daily quota in a 429's message: "requests per day", "..._per_day", "...PerDay...".
    private static final Pattern DAILY_QUOTA = Pattern.compile("per[ _]?day", Pattern.CASE_INSENSITIVE);

    private final Client client;
    private final String model;
    private final GenerateContentConfig config;

    /**
     * @param model     the model id, such as {@code gemini-3.8-flash}
     * @param maxTokens upper limit on the reply, thinking included
     * @param effort    the thinking level: {@code minimal}, {@code low}, {@code medium}, {@code high} or
     *                  {@code xhigh}; which of them a model accepts depends on the model
     * @throws IllegalArgumentException if Gemini has no such thinking level (it has no {@code max})
     */
    public GeminiBillExtractor(
            Client client, String model, long maxTokens, String effort, ExtractionInstructions instructions) {
        this.client = Objects.requireNonNull(client, "client");
        this.model = Objects.requireNonNull(model, "model");
        this.config = GenerateContentConfig.builder()
                .systemInstruction(Content.fromParts(Part.fromText(instructions.systemPrompt())))
                .responseMimeType(JSON)
                .responseJsonSchema(schema(instructions.answerSchema()))
                .maxOutputTokens(Math.toIntExact(maxTokens))
                .thinkingConfig(ThinkingConfig.builder().thinkingLevel(thinkingLevel(effort)))
                .build();
    }

    @Override
    public ExtractionResult extract(List<PageImage> pages) {
        Objects.requireNonNull(pages, "pages");
        if (pages.isEmpty()) {
            throw new IllegalArgumentException("At least one page is needed");
        }
        GenerateContentResponse response = send(request(pages));
        ModelAnswer answer = ModelAnswer.parse(answerText(response));
        return ExtractionResult.unmetered(answer.toExtractedBill(), response.modelVersion().orElse(model), tokens(response));
    }

    private static Content request(List<PageImage> pages) {
        List<Part> parts = new ArrayList<>();
        for (PageImage page : pages) {
            parts.add(Part.fromText(ExtractionInstructions.pageLabel(page)));
            parts.add(Part.fromBytes(page.bytes(), page.format().mediaType()));
        }
        parts.add(Part.fromText(ExtractionInstructions.TASK));
        return Content.builder().role(USER_ROLE).parts(parts).build();
    }

    /**
     * ApiException and GenAiIOException are the SDK's only public exceptions; both are turned into ours.
     * A 429 is a rate limit that passes within a minute, unless it says a daily quota is used up: then a
     * retry cannot help until the next day, so it is not retryable. The SDK hands over only the error's
     * message, not its quota details, so the daily quota is recognised from the message.
     */
    private GenerateContentResponse send(Content content) {
        try {
            return client.models.generateContent(model, content, config);
        } catch (ApiException e) {
            int status = e.code();
            if (status == TOO_MANY_REQUESTS && e.message() != null && DAILY_QUOTA.matcher(e.message()).find()) {
                log.warn("Gemini API answered HTTP 429: the daily quota is used up");
                throw new ExtractionException(
                        ExtractionFailure.QUOTA_USED_UP, "The model service has used up its quota for today. Fill in the form by hand, or try again tomorrow.",
                        false, e);
            }
            log.warn("Gemini API answered HTTP {}", status);
            throw new ExtractionException(ExtractionFailure.UNAVAILABLE, "The model service returned an error (HTTP " + status + ").", RetryableStatus.isRetryable(status), e);
        } catch (GenAiIOException e) {
            if (e.getCause() instanceof JsonProcessingException) {
                // The parser's message can quote the body, which can be text from the bill: keep it out.
                log.warn("Gemini API response could not be read");
                throw new ExtractionException(ExtractionFailure.ANSWER_UNUSABLE, INCOMPLETE_ANSWER, false, null);
            }
            log.warn("Gemini API could not be reached ({})", e.getCause() == null ? "no cause" : e.getCause().getClass().getSimpleName());
            throw new ExtractionException(ExtractionFailure.UNAVAILABLE, "The model service could not be reached.", true, e);
        }
    }

    /**
     * Reads the answer itself, not through the SDK's {@code text()}, which throws a bare exception for
     * most stop reasons; thought summaries are skipped.
     */
    private static String answerText(GenerateContentResponse response) {
        if (response.promptFeedback().flatMap(GenerateContentResponsePromptFeedback::blockReason).isPresent()) {
            throw new ExtractionException(ExtractionFailure.DECLINED, "The model declined to read this document.", false, null);
        }
        Candidate candidate = response.candidates().orElse(List.of()).stream()
                .findFirst()
                .orElseThrow(() -> new ExtractionException(ExtractionFailure.ANSWER_UNUSABLE, "The model returned no answer.", false, null));
        candidate.finishReason().ifPresent(GeminiBillExtractor::requireNormalStop);
        String text = candidate.content().flatMap(Content::parts).orElse(List.of()).stream()
                .filter(part -> !part.thought().orElse(false))
                .flatMap(part -> part.text().stream())
                .collect(Collectors.joining());
        if (text.isBlank()) {
            throw new ExtractionException(ExtractionFailure.ANSWER_UNUSABLE, "The model returned no answer.", false, null);
        }
        return text;
    }

    private static void requireNormalStop(FinishReason reason) {
        FinishReason.Known known = reason.knownEnum();
        if (known == FinishReason.Known.MAX_TOKENS) {
            throw new ExtractionException(ExtractionFailure.ANSWER_UNUSABLE, "The model's answer was cut off before it was complete.", false, null);
        }
        if (known != FinishReason.Known.STOP) {
            // A safety block, a recitation stop and the like: the reason is a code, never text from the bill.
            throw new ExtractionException(ExtractionFailure.ANSWER_UNUSABLE, "The model stopped without an answer (" + reason + ").", false, null);
        }
    }

    /** Thinking is billed as output, so it is counted with the answer. */
    private static TokenUsage tokens(GenerateContentResponse response) {
        GenerateContentResponseUsageMetadata usage = response.usageMetadata().orElseThrow(GeminiBillExtractor::incomplete);
        long input = usage.promptTokenCount().orElseThrow(GeminiBillExtractor::incomplete);
        long answer = usage.candidatesTokenCount().orElseThrow(GeminiBillExtractor::incomplete);
        long thinking = usage.thoughtsTokenCount().orElse(0);
        return new TokenUsage(input, answer + thinking);
    }

    private static ExtractionException incomplete() {
        log.warn("Gemini API response had no token counts");
        return new ExtractionException(ExtractionFailure.ANSWER_UNUSABLE, INCOMPLETE_ANSWER, false, null);
    }

    private static ThinkingLevel thinkingLevel(String effort) {
        try {
            return new ThinkingLevel(ThinkingLevel.Known.valueOf(effort.toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "Gemini has no thinking level '" + effort + "'; use minimal, low, medium, high or xhigh", e);
        }
    }

    private static Map<String, Object> schema(String json) {
        try {
            return new ObjectMapper().readValue(json, new TypeReference<Map<String, Object>>() { });
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("The answer schema is not valid JSON", e);
        }
    }
}
