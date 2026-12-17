package gr.energy.billform.config;

import gr.energy.billform.pricing.ModelPrice;
import gr.energy.billform.pricing.PriceList;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;

/**
 * Prices and the exchange rate the cost of each model call is computed from. Bound from
 * {@code app.pricing.*} and checked at startup.
 *
 * @param usdPerEur the ECB euro reference rate, quoted as US dollars for one euro
 * @param models    one entry per model; a list, because model ids contain dots, which a map key would split
 */
@Validated
@ConfigurationProperties("app.pricing")
public record PricingProperties(
        @NotNull @DecimalMin(value = "0", inclusive = false) BigDecimal usdPerEur,
        @NotEmpty List<@Valid Price> models) {

    /**
     * @param model      the model id, as {@code app.model} names it
     * @param source     the price page
     * @param readOn     the day the price was read from it
     * @param validUntil the last day the price applies, if the page announces a change; may be left out
     */
    public record Price(
            @NotBlank String model,
            @NotNull @DecimalMin("0") BigDecimal inputUsdPerMillionTokens,
            @NotNull @DecimalMin("0") BigDecimal outputUsdPerMillionTokens,
            @NotNull URI source,
            @NotNull @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate readOn,
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validUntil) {
    }

    /**
     * @throws IllegalArgumentException if a model is listed twice
     */
    public PriceList toPriceList() {
        Map<String, ModelPrice> prices = new HashMap<>();
        for (Price price : models) {
            ModelPrice modelPrice = new ModelPrice(
                    price.inputUsdPerMillionTokens(), price.outputUsdPerMillionTokens(), price.source(), price.readOn(),
                    Optional.ofNullable(price.validUntil()));
            if (prices.putIfAbsent(price.model(), modelPrice) != null) {
                throw new IllegalArgumentException("Model '" + price.model() + "' has more than one price in app.pricing.models");
            }
        }
        return new PriceList(prices, usdPerEur);
    }
}
