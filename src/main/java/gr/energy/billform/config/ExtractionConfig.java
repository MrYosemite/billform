package gr.energy.billform.config;

import gr.energy.billform.application.BillExtractor;
import gr.energy.billform.application.BillReader;
import gr.energy.billform.extraction.BillExtractorFactory;
import gr.energy.billform.extraction.ExtractionInstructions;
import gr.energy.billform.extraction.ModelProvider;
import gr.energy.billform.extraction.RetryingBillExtractor;
import gr.energy.billform.validation.FormValidator;
import gr.energy.billform.validation.SupplyAddressCrossCheck;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Wires the models chosen in {@code app.model.*}. API keys come only from the environment, one variable
 * per provider (see {@link ModelProvider#apiKeyVariable()}); each is read once here and handed to the
 * factory, which uses the same value to decide whether to call the model and to authenticate.
 */
@Configuration
class ExtractionConfig {

    /** The first call and one retry. With the single second reading, a bill costs at most three calls. */
    private static final int FIRST_READING_ATTEMPTS = 2;

    /** Makes the extractor for one model: {@link BillExtractorFactory#create} in the app, a fake in tests. */
    @FunctionalInterface
    interface Extractors {
        BillExtractor create(ModelProvider provider, String model, String effort, Duration timeout);
    }

    @Bean
    BillExtractorFactory billExtractorFactory(Environment environment, ModelProperties model, PricingProperties pricing) {
        Map<ModelProvider, String> apiKeys = new EnumMap<>(ModelProvider.class);
        for (ModelProvider provider : ModelProvider.values()) {
            apiKeys.put(provider, environment.getProperty(provider.apiKeyVariable(), ""));
        }
        return new BillExtractorFactory(
                apiKeys, model.maxTokens(), ExtractionInstructions.fromClasspath(), pricing.toPriceList());
    }

    @Bean
    BillReader billReader(BillExtractorFactory factory, ModelProperties model, FormValidator validator) {
        return billReader(factory::create, model, validator);
    }

    /**
     * The factory meters each model's calls. Only the first model is retried, around its meter, so every
     * attempt is timed and logged on its own. The second reading is a single call.
     *
     * @throws IllegalArgumentException if a model has no price, so the app does not start
     */
    static BillReader billReader(Extractors extractors, ModelProperties model, FormValidator validator) {
        BillExtractor firstReader = new RetryingBillExtractor(
                extractors.create(model.provider(), model.name(), level(model.effort()), model.timeout()),
                FIRST_READING_ATTEMPTS,
                model.retryBackoff());
        Optional<BillExtractor> secondReader = model.secondReadingIfSet()
                .map(second -> extractors.create(second.provider(), second.name(), level(second.effort()), second.timeout()));
        return new BillReader(firstReader, secondReader, validator, new SupplyAddressCrossCheck());
    }

    private static String level(ModelProperties.Effort effort) {
        return effort.name().toLowerCase(Locale.ROOT);
    }
}
