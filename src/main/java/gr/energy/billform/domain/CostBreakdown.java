package gr.energy.billform.domain;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.Objects;

/**
 * The cost of one model call, step by step: tokens × USD price per million tokens → USD → EUR.
 * Only the inputs are stored; every derived amount is computed from them, so the steps always add up.
 * The arithmetic is exact (no rounding); round only when displaying.
 */
public record CostBreakdown(
        TokenUsage tokens,
        BigDecimal inputUsdPerMillionTokens,
        BigDecimal outputUsdPerMillionTokens,
        BigDecimal usdToEurRate,
        LocalDate priceListDate,
        URI priceListSource) {

    private static final int MILLION_DECIMAL_PLACES = 6;

    public CostBreakdown {
        Objects.requireNonNull(tokens, "tokens");
        Objects.requireNonNull(inputUsdPerMillionTokens, "inputUsdPerMillionTokens");
        Objects.requireNonNull(outputUsdPerMillionTokens, "outputUsdPerMillionTokens");
        Objects.requireNonNull(usdToEurRate, "usdToEurRate");
        Objects.requireNonNull(priceListDate, "priceListDate");
        Objects.requireNonNull(priceListSource, "priceListSource");
        if (inputUsdPerMillionTokens.signum() < 0 || outputUsdPerMillionTokens.signum() < 0) {
            throw new IllegalArgumentException("Prices cannot be negative");
        }
        if (usdToEurRate.signum() <= 0) {
            throw new IllegalArgumentException("USD to EUR rate must be positive");
        }
    }

    public BigDecimal inputCostUsd() {
        return costUsd(tokens.inputTokens(), inputUsdPerMillionTokens);
    }

    public BigDecimal outputCostUsd() {
        return costUsd(tokens.outputTokens(), outputUsdPerMillionTokens);
    }

    public BigDecimal totalCostUsd() {
        return inputCostUsd().add(outputCostUsd());
    }

    public BigDecimal totalCostEur() {
        return totalCostUsd().multiply(usdToEurRate);
    }

    private static BigDecimal costUsd(long tokenCount, BigDecimal usdPerMillionTokens) {
        return BigDecimal.valueOf(tokenCount)
                .multiply(usdPerMillionTokens)
                .movePointLeft(MILLION_DECIMAL_PLACES);
    }
}
