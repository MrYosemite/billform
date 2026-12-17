package gr.energy.billform.config;

import gr.energy.billform.extraction.ModelProvider;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.Optional;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Which models read the bills and how. Bound from {@code app.model.*} and checked at startup.
 *
 * @param provider      whose API reads every bill; its key must be set in the provider's environment variable
 * @param name          the model that reads every bill: the provider's model id
 * @param effort        how much that model thinks before answering; more effort costs more output tokens.
 *                      Sent as Gemini's thinking level or as Claude's effort level. Not every model accepts
 *                      every level: Gemini has no {@code max} and Claude no {@code minimal} (the app then
 *                      does not start), and a level a model lacks is rejected by the API when the first
 *                      bill is read
 * @param secondReading the stronger model that reads a bill again when the first reading has a LOW or
 *                      invalid field; leave it out to read every bill once
 * @param maxTokens     upper limit on a reply. The model's thinking counts toward it as well as the answer.
 *                      At most 128,000, the output limit of the current Claude models; many Gemini models
 *                      allow less, and the API rejects a request above a model's own limit
 * @param timeout       longest wait for one call of the first model before it counts as failed
 * @param retryBackoff  wait before the first reading's one retry
 */
@Validated
@ConfigurationProperties("app.model")
public record ModelProperties(
        @NotNull ModelProvider provider,
        @NotBlank String name,
        @NotNull Effort effort,
        @Valid SecondReading secondReading,
        @Min(1024) @Max(128_000) long maxTokens,
        @NotNull @DurationMin(seconds = 1) Duration timeout,
        @NotNull @DurationMin(millis = 0) Duration retryBackoff) {

    public enum Effort { MINIMAL, LOW, MEDIUM, HIGH, XHIGH, MAX }

    /**
     * Named in full, provider included, so that switching the first model to another provider cannot leave
     * this one pointing at a model the new provider does not have.
     *
     * @param provider whose API makes the second reading; its key must be set as well
     * @param name     the stronger model's id
     * @param effort   how much it thinks before answering
     * @param timeout  longest wait for its one call
     */
    public record SecondReading(
            @NotNull ModelProvider provider,
            @NotBlank String name,
            @NotNull Effort effort,
            @NotNull @DurationMin(seconds = 1) Duration timeout) {
    }

    public Optional<SecondReading> secondReadingIfSet() {
        return Optional.ofNullable(secondReading);
    }
}
