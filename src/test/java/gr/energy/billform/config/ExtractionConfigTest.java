package gr.energy.billform.config;

import gr.energy.billform.application.ExtractionFailure;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gr.energy.billform.application.BillExtractor;
import gr.energy.billform.application.BillReader;
import gr.energy.billform.application.ExtractionException;
import gr.energy.billform.domain.BillReading;
import gr.energy.billform.domain.Confidence;
import gr.energy.billform.domain.ExtractedBill;
import gr.energy.billform.domain.ExtractedField;
import gr.energy.billform.domain.ExtractionResult;
import gr.energy.billform.domain.ImageFormat;
import gr.energy.billform.domain.PageImage;
import gr.energy.billform.domain.TokenUsage;
import gr.energy.billform.extraction.ModelProvider;
import gr.energy.billform.validation.FormValidator;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * Sets the keys as properties so the result does not depend on the shell the tests run in. Which adapter
 * each provider gets is tested on the factory; no test here lets a bill reach a real model service.
 */
class ExtractionConfigTest {

    private static final List<PageImage> PAGE = List.of(new PageImage(1, ImageFormat.JPEG, new byte[] {1}, 1, 1));
    private static final ExtractionException UNAVAILABLE =
            new ExtractionException(ExtractionFailure.UNAVAILABLE, "The model service returned an error (HTTP 503).", true, null);

    /** A price for each model the tests name. */
    private static final String[] PRICING = {
        "app.pricing.usd-per-eur=1.25",
        "app.pricing.models[0].model=gemini-3.5-flash-lite",
        "app.pricing.models[0].input-usd-per-million-tokens=0.30",
        "app.pricing.models[0].output-usd-per-million-tokens=2.50",
        "app.pricing.models[0].source=https://example.com/pricing",
        "app.pricing.models[0].read-on=2026-12-11",
        "app.pricing.models[1].model=gemini-3.8-flash",
        "app.pricing.models[1].input-usd-per-million-tokens=0.75",
        "app.pricing.models[1].output-usd-per-million-tokens=3.75",
        "app.pricing.models[1].source=https://example.com/pricing",
        "app.pricing.models[1].read-on=2026-12-11",
        "app.pricing.models[2].model=claude-opus-5-5",
        "app.pricing.models[2].input-usd-per-million-tokens=4.00",
        "app.pricing.models[2].output-usd-per-million-tokens=20.00",
        "app.pricing.models[2].source=https://example.com/pricing",
        "app.pricing.models[2].read-on=2026-12-11"
    };

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(ExtractionConfig.class, ValidationConfig.class, Enable.class)
            .withPropertyValues(
                    "app.model.provider=gemini",
                    "app.model.name=gemini-3.5-flash-lite",
                    "app.model.effort=minimal",
                    "app.model.timeout=20s",
                    "app.model.retry-backoff=0s",
                    "app.model.second-reading.provider=gemini",
                    "app.model.second-reading.name=gemini-3.8-flash",
                    "app.model.second-reading.effort=low",
                    "app.model.second-reading.timeout=60s",
                    "app.model.max-tokens=16000",
                    "ANTHROPIC_API_KEY=",
                    "GEMINI_API_KEY=")
            .withPropertyValues(PRICING);

    @Test
    void bothReadersAreWiredWhenTheProvidersKeyIsSet() {
        contextRunner.withPropertyValues("GEMINI_API_KEY=test-key-not-used")
                .run(context -> assertThat(context).hasSingleBean(BillReader.class));
    }

    @Test
    void theOtherProvidersKeyDoesNotCount() {
        contextRunner.withPropertyValues("ANTHROPIC_API_KEY=test-key-not-used")
                .run(context -> assertThatThrownBy(() -> context.getBean(BillReader.class).read(PAGE))
                        .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isFalse())
                        .hasMessage("Automatic reading is not set up on this server."));
    }

    @Test
    void theSecondReadingCanUseAnotherProvider() {
        contextRunner.withPropertyValues(
                        "app.model.second-reading.provider=anthropic",
                        "app.model.second-reading.name=claude-opus-5-5",
                        "app.model.second-reading.effort=medium",
                        "GEMINI_API_KEY=test-key-not-used",
                        "ANTHROPIC_API_KEY=test-key-not-used")
                .run(context -> assertThat(context).hasSingleBean(BillReader.class));
    }

    @Test
    void theSecondReadingCanBeLeftOut() {
        new ApplicationContextRunner()
                .withUserConfiguration(ExtractionConfig.class, ValidationConfig.class, Enable.class)
                .withPropertyValues(
                        "app.model.provider=anthropic",
                        "app.model.name=claude-opus-5-5",
                        "app.model.effort=medium",
                        "app.model.timeout=60s",
                        "app.model.retry-backoff=0s",
                        "app.model.max-tokens=16000",
                        "ANTHROPIC_API_KEY=test-key-not-used")
                .withPropertyValues(PRICING)
                .run(context -> assertThat(context).hasSingleBean(BillReader.class));
    }

    @Test
    void aModelWithoutAPriceStopsStartupEvenWithoutAKey() {
        contextRunner.withPropertyValues("app.model.second-reading.name=gemini-9-unpriced")
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseMessage("No price for model 'gemini-9-unpriced': add it to app.pricing.models"));
    }

    @Test
    void anEffortLevelTheFirstModelLacksStopsStartup() {
        contextRunner.withPropertyValues("app.model.effort=max", "GEMINI_API_KEY=test-key-not-used")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void anEffortLevelTheSecondModelLacksStopsStartup() {
        contextRunner.withPropertyValues(
                        "app.model.second-reading.provider=anthropic", "app.model.second-reading.effort=minimal",
                        "GEMINI_API_KEY=test-key-not-used", "ANTHROPIC_API_KEY=test-key-not-used")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void eachModelIsBuiltFromItsOwnSettingsAndOnlyTheFirstIsRetriedSoABillCostsAtMostThreeCalls() {
        Map<String, Model> models = new HashMap<>();
        models.put("gemini-3.5-flash-lite", new Model(UNAVAILABLE, lowCity()));
        models.put("gemini-3.8-flash", new Model(UNAVAILABLE, UNAVAILABLE));
        List<String> built = new ArrayList<>();
        ExtractionConfig.Extractors extractors = (provider, name, effort, timeout) -> {
            built.add(provider + " " + name + " " + effort + " " + timeout.toSeconds() + "s");
            return models.get(name);
        };

        BillReading reading = ExtractionConfig.billReader(extractors, settings(), FormValidator.standard()).read(PAGE);

        assertThat(built).containsExactly("GEMINI gemini-3.5-flash-lite minimal 20s", "ANTHROPIC gemini-3.8-flash low 60s");
        assertThat(models.get("gemini-3.5-flash-lite").calls).isEqualTo(2);
        assertThat(models.get("gemini-3.8-flash").calls).isEqualTo(1);
        assertThat(reading.readings()).singleElement().satisfies(first -> assertThat(first.attempts()).isEqualTo(2));
    }

    /** Different providers for the two readings, so a mix-up between them shows. */
    private static ModelProperties settings() {
        return new ModelProperties(
                ModelProvider.GEMINI, "gemini-3.5-flash-lite", ModelProperties.Effort.MINIMAL,
                new ModelProperties.SecondReading(
                        ModelProvider.ANTHROPIC, "gemini-3.8-flash", ModelProperties.Effort.LOW, Duration.ofSeconds(60)),
                16000, Duration.ofSeconds(20), Duration.ZERO);
    }

    private static ExtractedBill lowCity() {
        return new ExtractedBill(
                ExtractedField.of("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", Confidence.HIGH),
                ExtractedField.of("ΑΙΟΛΟΥ 8", Confidence.HIGH),
                ExtractedField.of("105 51", Confidence.HIGH),
                ExtractedField.of("ΑΘΗΝΑ", Confidence.LOW),
                ExtractedField.of("1 23456789-01 2", Confidence.HIGH));
    }

    /** Gives each scripted outcome in turn, a bill or a failure; the last one repeats. */
    private static final class Model implements BillExtractor {

        private final List<Object> outcomes;
        private int calls;

        Model(Object... outcomes) {
            this.outcomes = List.of(outcomes);
        }

        @Override
        public ExtractionResult extract(List<PageImage> pages) {
            Object outcome = outcomes.get(Math.min(calls, outcomes.size() - 1));
            calls++;
            if (outcome instanceof ExtractionException failure) {
                throw failure;
            }
            return ExtractionResult.unmetered((ExtractedBill) outcome, "test-model", new TokenUsage(100, 10));
        }
    }

    @EnableConfigurationProperties({ModelProperties.class, PricingProperties.class})
    static class Enable {
    }
}
