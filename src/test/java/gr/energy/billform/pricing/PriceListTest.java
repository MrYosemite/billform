package gr.energy.billform.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import gr.energy.billform.domain.CostBreakdown;
import gr.energy.billform.domain.TokenUsage;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;

class PriceListTest {

    private static final URI SOURCE = URI.create("https://example.com/pricing");
    private static final LocalDate READ_ON = LocalDate.of(2026, 12, 11);
    private static final ModelPrice FLASH_LITE = new ModelPrice(new BigDecimal("0.30"), new BigDecimal("2.50"), SOURCE, READ_ON);

    /** 1.25 dollars for a euro, so a dollar is exactly 0.8 euro and the sums stay readable. */
    private final PriceList prices = new PriceList(Map.of("test-model", FLASH_LITE), new BigDecimal("1.25"));

    @Test
    void aCallIsPricedWithItsModelsPriceAndTheInverseOfTheEcbRate() {
        CostBreakdown cost = prices.cost("test-model", new TokenUsage(1_000_000, 100_000));

        assertThat(cost.inputCostUsd()).isEqualByComparingTo("0.30");
        assertThat(cost.outputCostUsd()).isEqualByComparingTo("0.25");
        assertThat(cost.usdToEurRate()).isEqualByComparingTo("0.8");
        assertThat(cost.totalCostEur()).isEqualByComparingTo("0.44");
    }

    @Test
    void theCostNamesThePriceItUsed() {
        CostBreakdown cost = prices.cost("test-model", new TokenUsage(1, 1));

        assertThat(cost.priceListSource()).isEqualTo(SOURCE);
        assertThat(cost.priceListDate()).isEqualTo(READ_ON);
    }

    @Test
    void theEcbRateIsTurnedAroundToTenSignificantDigits() {
        PriceList atTodaysRate = new PriceList(Map.of("test-model", FLASH_LITE), new BigDecimal("1.0820"));

        assertThat(atTodaysRate.cost("test-model", new TokenUsage(1, 1)).usdToEurRate()).isEqualByComparingTo("0.9242144177");
    }

    @Test
    void aModelWithoutAPriceIsNotCovered() {
        assertThat(prices.covers("test-model")).isTrue();
        assertThat(prices.covers("other-model")).isFalse();
        assertThatIllegalArgumentException()
                .isThrownBy(() -> prices.cost("other-model", new TokenUsage(1, 1)))
                .withMessage("No price for model 'other-model'");
    }

    @Test
    void aPriceUsedAfterItsLastDayStillPricesTheCallButWarnsOncePerModel() {
        ModelPrice introductory = new ModelPrice(
                new BigDecimal("0.75"), new BigDecimal("3.75"), SOURCE, READ_ON, Optional.of(LocalDate.of(2026, 12, 31)));
        Logger logger = (Logger) LoggerFactory.getLogger(PriceList.class);
        ListAppender<ILoggingEvent> logged = new ListAppender<>();
        logged.start();
        logger.addAppender(logged);
        try {
            PriceList onLastDay = new PriceList(Map.of("test-model", introductory), BigDecimal.ONE, on("2026-12-31"));
            onLastDay.cost("test-model", new TokenUsage(1, 1));
            assertThat(logged.list).isEmpty();

            PriceList dayAfter = new PriceList(Map.of("test-model", introductory), BigDecimal.ONE, on("2027-01-01"));
            CostBreakdown cost = dayAfter.cost("test-model", new TokenUsage(1_000_000, 0));
            dayAfter.cost("test-model", new TokenUsage(1, 1));

            assertThat(cost.totalCostUsd()).isEqualByComparingTo("0.75");
            assertThat(logged.list).extracting(ILoggingEvent::getFormattedMessage).containsExactly(
                    "The price of test-model in app.pricing applied until 2026-12-31: its costs may be wrong until it is updated");
        } finally {
            logger.detachAppender(logged);
        }
    }

    private static Clock on(String day) {
        return Clock.fixed(LocalDate.parse(day).atTime(12, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1.08"})
    void theRateMustBePositive(String usdPerEur) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new PriceList(Map.of("test-model", FLASH_LITE), new BigDecimal(usdPerEur)));
    }

    @Test
    void aPriceCannotBeNegative() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ModelPrice(new BigDecimal("-0.30"), new BigDecimal("2.50"), SOURCE, READ_ON));
    }
}
