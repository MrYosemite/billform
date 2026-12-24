package gr.energy.billform.validation;

import static org.assertj.core.api.Assertions.assertThat;

import gr.energy.billform.domain.IssueCode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class FullNameValidatorTest {

    private final FullNameValidator validator = new FullNameValidator();

    @ParameterizedTest
    @ValueSource(strings = {"300000111222", "1 23456780-01 4", "Α 12345", "ΑΡ. 300000111222", "- / -"})
    void aValueWithNoLettersOrMostlyDigitsIsNotAName(String value) {
        assertThat(validator.check(value)).contains(IssueCode.FULL_NAME_NOT_A_NAME);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ΔΟΚΙΜΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ", "O'Brien Anna-Maria", "3Α ΕΜΠΟΡΙΚΗ ΑΕ", "ΚΑΦΕ 24 ΩΡΕΣ ΟΕ", "Studio 54 IKE", "Α1"})
    void peopleAndCompaniesWithADigitInTheirNamePass(String value) {
        assertThat(validator.check(value)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void anEmptyValueIsLeftToTheRequiredCheck(String value) {
        assertThat(validator.check(value)).isEmpty();
    }
}
