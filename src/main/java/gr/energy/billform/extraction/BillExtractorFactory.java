package gr.energy.billform.extraction;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import gr.energy.billform.application.BillExtractor;
import gr.energy.billform.application.ExtractionException;
import gr.energy.billform.application.ExtractionFailure;
import gr.energy.billform.pricing.PriceList;
import java.time.Duration;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Builds the extractor for a provider and model. The app asks for one at startup, from its settings; the
 * measurement runner asks for one per model it compares. Only this class knows how each vendor's client
 * is set up: the key, the timeout, and no retries inside the SDK. Each extractor it builds is metered
 * ({@link MeteredBillExtractor}), so every model call is timed, priced and logged.
 *
 * <p>Without a key for the chosen provider it still returns an extractor, one that fails at once with a
 * clear message, so the app starts, no bill is sent anywhere, and the user fills in the form by hand. That
 * one is not metered: it calls no model, so there is nothing to time or price.
 */
public final class BillExtractorFactory {

    private static final Logger log = LoggerFactory.getLogger(BillExtractorFactory.class);

    private static final int SINGLE_ATTEMPT = 1;
    private static final BillExtractor NOT_SET_UP = pages -> {
        throw new ExtractionException(ExtractionFailure.NOT_SET_UP, "Automatic reading is not set up on this server.", false, null);
    };

    private final Map<ModelProvider, String> apiKeys;
    private final long maxTokens;
    private final ExtractionInstructions instructions;
    private final PriceList prices;
    private final Set<ModelProvider> reportedMissingKeys = Collections.synchronizedSet(EnumSet.noneOf(ModelProvider.class));

    /**
     * @param apiKeys   each provider's API key; a missing or blank key means that provider is not set up
     * @param maxTokens upper limit on each reply, thinking included
     * @param prices    the price of every model this factory may be asked for
     */
    public BillExtractorFactory(
            Map<ModelProvider, String> apiKeys, long maxTokens, ExtractionInstructions instructions, PriceList prices) {
        this.apiKeys = new EnumMap<>(ModelProvider.class);
        this.apiKeys.putAll(Objects.requireNonNull(apiKeys, "apiKeys"));
        this.maxTokens = maxTokens;
        this.instructions = Objects.requireNonNull(instructions, "instructions");
        this.prices = Objects.requireNonNull(prices, "prices");
    }

    /**
     * @param effort  how much the model thinks: Claude's effort level or Gemini's thinking level
     * @param timeout longest wait for one call of this model
     * @throws IllegalArgumentException if the model has no price, or the provider has no such effort level
     */
    public BillExtractor create(ModelProvider provider, String model, String effort, Duration timeout) {
        Objects.requireNonNull(provider, "provider");
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(effort, "effort");
        Objects.requireNonNull(timeout, "timeout");
        // Before the key: a model without a price stops startup even where no key is set, as in the tests.
        if (!prices.covers(model)) {
            throw new IllegalArgumentException("No price for model '" + model + "': add it to app.pricing.models");
        }
        String apiKey = apiKeys.getOrDefault(provider, "");
        if (apiKey == null || apiKey.isBlank()) {
            // Once per provider, however many models of it are asked for.
            if (reportedMissingKeys.add(provider)) {
                log.warn("{} is not set: bills will not be read automatically", provider.apiKeyVariable());
            }
            return NOT_SET_UP;
        }
        return new MeteredBillExtractor(adapter(provider, model, effort, timeout, apiKey), model, prices);
    }

    BillExtractor adapter(ModelProvider provider, String model, String effort, Duration timeout, String apiKey) {
        return switch (provider) {
            case ANTHROPIC -> new AnthropicBillExtractor(anthropicClient(apiKey, timeout), model, maxTokens, effort, instructions);
            case GEMINI -> new GeminiBillExtractor(geminiClient(apiKey, timeout), model, maxTokens, effort, instructions);
        };
    }

    AnthropicClient anthropicClient(String apiKey, Duration timeout) {
        return AnthropicOkHttpClient.builder()
                .apiKey(apiKey)
                .timeout(timeout)
                // The SDK retries nothing itself: the app decides what is worth retrying
                // (ExtractionException.isRetryable), so retries never stack up.
                .maxRetries(0)
                .build();
    }

    Client geminiClient(String apiKey, Duration timeout) {
        return Client.builder()
                .apiKey(apiKey)
                // The key is for the Gemini API: an environment variable must not switch the SDK to Vertex AI.
                .vertexAI(false)
                .httpOptions(HttpOptions.builder()
                        .timeout(Math.toIntExact(timeout.toMillis()))
                        // One attempt: the SDK would otherwise try up to five times, under the app's own retry.
                        .retryOptions(HttpRetryOptions.builder().attempts(SINGLE_ATTEMPT))
                        .build())
                .build();
    }
}
