package gr.energy.billform.validation;

import gr.energy.billform.domain.IssueCode;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RequiredFieldValidatorTest {

    private final RequiredFieldValidator validator = new RequiredFieldValidator();

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "-", ".", "/", "—", "- -", "?"})
    void aValueWithoutALetterOrDigitIsMissing(String value) {
        assertThat(validator.check(value)).contains(IssueCode.FIELD_REQUIRED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Α", "8", "ΑΙΟΛΟΥ 8", "Δ. ΚΑΛΑΜΑΡΙΑΣ", "o'neill"})
    void aValueWithALetterOrDigitIsFilledIn(String value) {
        assertThat(validator.check(value)).isEmpty();
    }
}
