package gr.energy.billform.validation;

import gr.energy.billform.domain.IssueCode;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The printed shapes are those of HEDNO's example and of the sample bills, with made-up digits. */
class SupplyNumberValidatorTest {

    private final SupplyNumberValidator validator = new SupplyNumberValidator();

    @ParameterizedTest
    @CsvSource({
        // HEDNO's own example: 1 + 8 + 2 digits and one more after them.
        "'1 23456789-01 5', 12345678901",
        // The short form some bills print: the 11 digits only.
        "'1-23456789-01',   12345678901",
        // The first digit printed together with the next eight.
        "'223456789-01 5',  22345678901",
        "'12345678901',     12345678901",
        "'123456789015',    12345678901",
        // A typographic hyphen and an en dash, as a PDF or a model may produce them.
        "'1 23456789‐01 5', 12345678901",
        "'1 23456789–01',   12345678901",
        // Figure dash, em dash, minus sign, full-width hyphen-minus.
        "'1 23456789\u201201', 12345678901",
        "'1 23456789\u201401', 12345678901",
        "'1 23456789\u221201', 12345678901",
        "'1 23456789\uff0d01', 12345678901"})
    void elevenOrTwelveDigitsAreAcceptedAndTheCanonicalFormIsTheFirstEleven(String printed, String canonical) {
        assertThat(validator.check(printed)).isEmpty();
        assertThat(SupplyNumberValidator.canonical(printed)).contains(canonical);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "1 23456789",          // too short
        "1 23456789-0",
        "1 23456789-01 56",    // too long
        "1 23456789-Ο1 5",     // a Greek capital omicron, not a zero
        "1.23456789.01",
        "ΑΡ. ΠΑΡΟΧΗΣ 1 23456789-01"})
    void anythingElseIsRejected(String printed) {
        assertThat(validator.check(printed)).contains(IssueCode.SUPPLY_NUMBER_NOT_11_DIGITS);
        assertThat(SupplyNumberValidator.canonical(printed)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void anEmptyValueIsLeftToTheRequiredCheck(String printed) {
        assertThat(validator.check(printed)).isEmpty();
    }
}
