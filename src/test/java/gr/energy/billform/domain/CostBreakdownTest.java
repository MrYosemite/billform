package gr.energy.billform.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class CostBreakdownTest {

    private static final LocalDate PRICE_DATE = LocalDate.of(2026, 12, 1);
    private static final URI SOURCE = URI.create("https://example.com/pricing");

    @Test
    void computesEachStepExactly() {
        CostBreakdown cost = new CostBreakdown(
                new TokenUsage(2_000, 500), new BigDecimal("3"), new BigDecimal("15"),
                new BigDecimal("0.86"), PRICE_DATE, SOURCE);

        assertThat(cost.inputCostUsd()).isEqualByComparingTo("0.006");
        assertThat(cost.outputCostUsd()).isEqualByComparingTo("0.0075");
        assertThat(cost.totalCostUsd()).isEqualByComparingTo("0.0135");
        assertThat(cost.totalCostEur()).isEqualByComparingTo("0.01161");
    }

    @Test
    void rejectsNonPositiveExchangeRate() {
        assertThatIllegalArgumentException().isThrownBy(() -> new CostBreakdown(
                new TokenUsage(1, 1), BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ZERO, PRICE_DATE, SOURCE));
    }
}
