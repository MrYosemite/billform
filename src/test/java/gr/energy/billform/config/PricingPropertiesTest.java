package gr.energy.billform.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import gr.energy.billform.domain.CostBreakdown;
import gr.energy.billform.domain.TokenUsage;
import gr.energy.billform.pricing.PriceList;
import java.net.URI;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class PricingPropertiesTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(Enable.class)
            .withPropertyValues(
                    "app.pricing.usd-per-eur=1.25",
                    "app.pricing.models[0].model=gemini-3.5-flash-lite",
                    "app.pricing.models[0].input-usd-per-million-tokens=0.30",
                    "app.pricing.models[0].output-usd-per-million-tokens=2.50",
                    "app.pricing.models[0].source=https://example.com/pricing",
                    "app.pricing.models[0].read-on=2026-12-11");

    @Test
    void validSettingsMakeAPriceList() {
        contextRunner.run(context -> {
            CostBreakdown cost = context.getBean(PricingProperties.class).toPriceList()
                    .cost("gemini-3.5-flash-lite", new TokenUsage(1_000_000, 100_000));
            assertThat(cost.totalCostUsd()).isEqualByComparingTo("0.55");
            assertThat(cost.totalCostEur()).isEqualByComparingTo("0.44");
            assertThat(cost.priceListSource()).isEqualTo(URI.create("https://example.com/pricing"));
            assertThat(cost.priceListDate()).isEqualTo(LocalDate.of(2026, 12, 11));
        });
    }

    @Test
    void aPriceCanNameItsLastDay() {
        contextRunner.withPropertyValues("app.pricing.models[0].valid-until=2026-12-31")
                .run(context -> assertThat(context.getBean(PricingProperties.class).models())
                        .singleElement().satisfies(price -> assertThat(price.validUntil()).isEqualTo(LocalDate.of(2026, 12, 31))));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "app.pricing.usd-per-eur=0",
        "app.pricing.usd-per-eur=",
        "app.pricing.models[0].model= ",
        "app.pricing.models[0].input-usd-per-million-tokens=-0.30",
        "app.pricing.models[0].output-usd-per-million-tokens=",
        "app.pricing.models[0].source=",
        "app.pricing.models[0].read-on=11/12/2026",
        "app.pricing.models[0].valid-until=31/12/2026"})
    void invalidSettingStopsStartup(String setting) {
        contextRunner.withPropertyValues(setting).run(context -> assertThat(context).hasFailed());
    }

    @Test
    void aModelPricedTwiceIsRejected() {
        contextRunner.withPropertyValues(
                        "app.pricing.models[1].model=gemini-3.5-flash-lite",
                        "app.pricing.models[1].input-usd-per-million-tokens=0.10",
                        "app.pricing.models[1].output-usd-per-million-tokens=0.40",
                        "app.pricing.models[1].source=https://example.com/pricing",
                        "app.pricing.models[1].read-on=2026-12-11")
                .run(context -> assertThatIllegalArgumentException()
                        .isThrownBy(() -> context.getBean(PricingProperties.class).toPriceList())
                        .withMessageContaining("gemini-3.5-flash-lite"));
    }

    /** The shipped application.yml: every model it names has a price, so the app starts with it. */
    @Test
    void theShippedSettingsPriceEveryModelTheyName() {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
                .withUserConfiguration(Enable.class, EnableModel.class)
                .run(context -> {
                    ModelProperties model = context.getBean(ModelProperties.class);
                    PriceList prices = context.getBean(PricingProperties.class).toPriceList();
                    assertThat(prices.covers(model.name())).isTrue();
                    assertThat(model.secondReadingIfSet()).hasValueSatisfying(
                            second -> assertThat(prices.covers(second.name())).isTrue());
                });
    }

    @EnableConfigurationProperties(PricingProperties.class)
    static class Enable {
    }

    @EnableConfigurationProperties(ModelProperties.class)
    static class EnableModel {
    }
}
