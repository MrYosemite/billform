package gr.energy.billform.pricing;

import gr.energy.billform.domain.CostBreakdown;
import gr.energy.billform.domain.TokenUsage;
import java.math.BigDecimal;
import java.math.MathContext;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The price of each model the app may call, and the euro exchange rate. Both come from the settings, not
 * from code and not from the network at runtime: prices change, and a cost must say which price it used.
 * Turns the tokens of one call into a step-by-step {@link CostBreakdown}.
 *
 * <p>A price used after its last day still prices the call, since the call has been made, but a warning
 * says once per model that the settings need the new price.
 */
public final class PriceList {

    private static final Logger log = LoggerFactory.getLogger(PriceList.class);
    /** Ten significant digits: far below a cent on any bill, and the same rate every time. */
    private static final MathContext RATE_PRECISION = new MathContext(10);

    private final Map<String, ModelPrice> prices;
    private final BigDecimal usdToEur;
    private final Clock clock;
    private final Set<String> reportedOutdated = ConcurrentHashMap.newKeySet();

    /**
     * @param prices    by model id, as the app is configured to call it
     * @param usdPerEur the ECB reference rate, which is quoted as US dollars for one euro
     */
    public PriceList(Map<String, ModelPrice> prices, BigDecimal usdPerEur) {
        this(prices, usdPerEur, Clock.systemDefaultZone());
    }

    PriceList(Map<String, ModelPrice> prices, BigDecimal usdPerEur, Clock clock) {
        Objects.requireNonNull(usdPerEur, "usdPerEur");
        if (usdPerEur.signum() <= 0) {
            throw new IllegalArgumentException("The exchange rate must be positive");
        }
        this.prices = Map.copyOf(Objects.requireNonNull(prices, "prices"));
        this.usdToEur = BigDecimal.ONE.divide(usdPerEur, RATE_PRECISION);
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public boolean covers(String model) {
        return prices.containsKey(model);
    }

    /**
     * @throws IllegalArgumentException if the model has no price
     */
    public CostBreakdown cost(String model, TokenUsage tokens) {
        ModelPrice price = prices.get(model);
        if (price == null) {
            throw new IllegalArgumentException("No price for model '" + model + "'");
        }
        LocalDate today = LocalDate.now(clock);
        price.validUntil()
                .filter(today::isAfter)
                .filter(lastDay -> reportedOutdated.add(model))
                .ifPresent(lastDay -> log.warn(
                        "The price of {} in app.pricing applied until {}: its costs may be wrong until it is updated",
                        model, lastDay));
        return new CostBreakdown(
                tokens,
                price.inputUsdPerMillionTokens(),
                price.outputUsdPerMillionTokens(),
                usdToEur,
                price.readOn(),
                price.source());
    }
}
