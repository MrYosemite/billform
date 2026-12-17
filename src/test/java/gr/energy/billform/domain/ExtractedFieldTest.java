package gr.energy.billform.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class ExtractedFieldTest {

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "\t\n", " "})
    void missingOrBlankValueMeansNotFound(String modelValue) {
        ExtractedField field = ExtractedField.of(modelValue, Confidence.HIGH);

        assertThat(field.value()).isEmpty();
    }

    @Test
    void confidenceCanBeLoweredButNeverRaised() {
        ExtractedField high = ExtractedField.of("ΑΘΗΝΑ", Confidence.HIGH);
        ExtractedField low = ExtractedField.of("ΑΘΗΝΑ", Confidence.LOW);

        assertThat(high.withConfidenceAtMost(Confidence.MEDIUM)).isEqualTo(ExtractedField.of("ΑΘΗΝΑ", Confidence.MEDIUM));
        assertThat(low.withConfidenceAtMost(Confidence.MEDIUM)).isEqualTo(low);
    }

    @Test
    void missingValueAlwaysHasLowConfidence() {
        ExtractedField missingButSure = ExtractedField.of(null, Confidence.HIGH);

        assertThat(missingButSure).isEqualTo(ExtractedField.notFound());
        assertThat(missingButSure.confidence()).isEqualTo(Confidence.LOW);
    }

    @Test
    void keepsGreekTextAndStripsSurroundingWhitespace() {
        ExtractedField field = ExtractedField.of("  ΠΑΠΑΔΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ ", Confidence.MEDIUM);

        assertThat(field.value()).contains("ΠΑΠΑΔΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ");
        assertThat(field.confidence()).isEqualTo(Confidence.MEDIUM);
    }

    @Test
    void collapsesLineBreaksAndRepeatedSpacesInsideTheValue() {
        ExtractedField field = ExtractedField.of("ΕΡΜΟΥ  12\nΑΘΗΝΑ  105 63", Confidence.HIGH);

        assertThat(field.value()).contains("ΕΡΜΟΥ 12 ΑΘΗΝΑ 105 63");
    }
}
