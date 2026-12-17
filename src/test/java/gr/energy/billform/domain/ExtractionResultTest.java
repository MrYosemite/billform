package gr.energy.billform.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import org.junit.jupiter.api.Test;

class ExtractionResultTest {

    private static final ExtractedBill EMPTY_BILL = new ExtractedBill(
            ExtractedField.notFound(), ExtractedField.notFound(), ExtractedField.notFound(),
            ExtractedField.notFound(), ExtractedField.notFound());

    @Test
    void rejectsBlankModelName() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> ExtractionResult.unmetered(EMPTY_BILL, " ", new TokenUsage(1, 1)));
    }

    @Test
    void aResultTakesAtLeastOneAttempt() {
        ExtractionResult result = ExtractionResult.unmetered(EMPTY_BILL, "model", new TokenUsage(1, 1));

        assertThat(result.attempts()).isEqualTo(1);
        assertThat(result.withAttempts(2).attempts()).isEqualTo(2);
        assertThatIllegalArgumentException().isThrownBy(() -> result.withAttempts(0));
    }

    @Test
    void withMetricsNamesTheMissingArgument() {
        ExtractionResult result = ExtractionResult.unmetered(EMPTY_BILL, "model", new TokenUsage(1, 1));

        assertThatNullPointerException()
                .isThrownBy(() -> result.withMetrics(null))
                .withMessage("usageMetrics");
    }
}
