package gr.energy.billform.pricing;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/**
 * One model's list price in US dollars per million tokens, with the page it was read from and the day it
 * was read. Thinking tokens are billed as output by both providers, so they need no price of their own.
 *
 * @param validUntil the last day the price applies, when the price page announces a change
 */
public record ModelPrice(
        BigDecimal inputUsdPerMillionTokens,
        BigDecimal outputUsdPerMillionTokens,
        URI source,
        LocalDate readOn,
        Optional<LocalDate> validUntil) {

    public ModelPrice {
        Objects.requireNonNull(inputUsdPerMillionTokens, "inputUsdPerMillionTokens");
        Objects.requireNonNull(outputUsdPerMillionTokens, "outputUsdPerMillionTokens");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(readOn, "readOn");
        Objects.requireNonNull(validUntil, "validUntil");
        if (inputUsdPerMillionTokens.signum() < 0 || outputUsdPerMillionTokens.signum() < 0) {
            throw new IllegalArgumentException("Prices cannot be negative");
        }
    }

    /** A price with no announced end. */
    public ModelPrice(BigDecimal inputUsdPerMillionTokens, BigDecimal outputUsdPerMillionTokens, URI source, LocalDate readOn) {
        this(inputUsdPerMillionTokens, outputUsdPerMillionTokens, source, readOn, Optional.empty());
    }
}
