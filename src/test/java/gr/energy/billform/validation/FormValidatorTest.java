package gr.energy.billform.validation;

import gr.energy.billform.domain.IssueCode;
import static org.assertj.core.api.Assertions.assertThat;

import gr.energy.billform.domain.BillForm;
import gr.energy.billform.domain.FormField;
import gr.energy.billform.domain.ValidationIssue;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class FormValidatorTest {

    private static final BillForm VALID = new BillForm(
            "ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "ΑΙΟΛΟΥ 8", "105 51", "ΑΘΗΝΑ", "1 23456789-01 2");

    private final FormValidator validator = FormValidator.standard();

    @Test
    void aCompleteWellFormedFormHasNoIssues() {
        assertThat(validator.validate(VALID)).isEmpty();
    }

    @Test
    void everyFieldIsRequired() {
        assertThat(validator.validate(new BillForm("", "", "", "", "")))
                .extracting(ValidationIssue::field)
                .containsExactly(FormField.values());
    }

    /** As a user may paste them: a zero-width space and a minus sign in the supply number, a no-break space in the postal code. */
    @Test
    void valuesPastedWithInvisibleOrTypographicCharactersAreValid() {
        BillForm pasted = new BillForm("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "ΑΙΟΛΟΥ 8", "105\u00a051", "ΑΘΗΝΑ", "1\u200b 23456789\u221201 2");

        assertThat(validator.validate(pasted)).isEmpty();
    }

    @Test
    void aValueOfOnlyInvisibleCharactersIsReportedAsMissing() {
        BillForm invisibleName = new BillForm("\u200b\u200b", "ΑΙΟΛΟΥ 8", "105 51", "ΑΘΗΝΑ", "1 23456789-01 2");

        assertThat(validator.validate(invisibleName)).containsExactly(
                new ValidationIssue(FormField.FULL_NAME, IssueCode.FIELD_REQUIRED));
    }

    @Test
    void aPlaceholderTypedToGetPastTheFormIsReportedAsMissing() {
        BillForm placeholders = new BillForm("-", "ΑΙΟΛΟΥ 8", "105 51", ".", "1 23456789-01 2");

        assertThat(validator.validate(placeholders)).containsExactly(
                new ValidationIssue(FormField.FULL_NAME, IssueCode.FIELD_REQUIRED),
                new ValidationIssue(FormField.CITY_AREA, IssueCode.FIELD_REQUIRED));
    }

    @Test
    void anEmptyFieldIsReportedAsMissingAndNotAlsoAsBadlyFormatted() {
        BillForm noPostalCode = new BillForm("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "ΑΙΟΛΟΥ 8", "", "ΑΘΗΝΑ", "1 23456789-01 2");

        assertThat(validator.validate(noPostalCode))
                .containsExactly(new ValidationIssue(FormField.POSTAL_CODE, IssueCode.FIELD_REQUIRED));
    }

    @Test
    void issuesComeInFieldOrderWithAtMostOnePerField() {
        BillForm badCodes = new BillForm("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "ΑΙΟΛΟΥ 8", "1055", "ΑΘΗΝΑ", "1 2345");

        List<ValidationIssue> issues = validator.validate(badCodes);

        assertThat(issues).extracting(ValidationIssue::field).containsExactly(FormField.POSTAL_CODE, FormField.SUPPLY_NUMBER);
    }

    @Test
    void aNumberInPlaceOfTheNameIsAnIssue() {
        BillForm numberAsName = new BillForm("300000111222", "ΑΙΟΛΟΥ 8", "105 51", "ΑΘΗΝΑ", "1 23456789-01 2");

        assertThat(validator.validate(numberAsName)).extracting(ValidationIssue::field).containsExactly(FormField.FULL_NAME);
    }

    @Test
    void theFirstValidatorInAChainThatFindsAProblemDecides() {
        FieldValidator first = value -> Optional.of(IssueCode.FIELD_REQUIRED);
        FieldValidator second = value -> Optional.of(IssueCode.POSTAL_CODE_NOT_5_DIGITS);
        FormValidator chained = new FormValidator(Map.of(FormField.CITY_AREA, List.of(first, second)));

        assertThat(chained.validate(VALID)).containsExactly(new ValidationIssue(FormField.CITY_AREA, IssueCode.FIELD_REQUIRED));
    }
}
