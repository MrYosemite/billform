package gr.energy.billform.validation;

import gr.energy.billform.domain.IssueCode;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PostalCodeValidatorTest {

    private final PostalCodeValidator validator = new PostalCodeValidator();

    @ParameterizedTest
    @CsvSource({
        "'10551',  10551",
        "'105 51', 10551",
        "'1 0 5 5 1', 10551"})
    void spacesAreIgnoredAndTheCanonicalFormIsFiveDigits(String printed, String canonical) {
        assertThat(validator.check(printed)).isEmpty();
        assertThat(PostalCodeValidator.canonical(printed)).contains(canonical);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1055", "105511", "105-51", "1Ο551", "ΤΚ 10551", "ΑΘΗΝΑ"})
    void anythingButFiveDigitsIsRejected(String printed) {
        assertThat(validator.check(printed)).contains(IssueCode.POSTAL_CODE_NOT_5_DIGITS);
        assertThat(PostalCodeValidator.canonical(printed)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void anEmptyValueIsLeftToTheRequiredCheck(String printed) {
        assertThat(validator.check(printed)).isEmpty();
    }
}
