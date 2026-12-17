package gr.energy.billform.validation;

import java.util.Map;
import gr.energy.billform.domain.IssueCode;
import static org.assertj.core.api.Assertions.assertThat;

import gr.energy.billform.domain.Confidence;
import gr.energy.billform.domain.ExtractedBill;
import gr.energy.billform.domain.ExtractedField;
import gr.energy.billform.domain.FormField;
import gr.energy.billform.domain.MailingAddress;
import gr.energy.billform.domain.ValidationIssue;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The case that prompted the check: a bill whose supply line names the city and whose mailing address,
 * with the same street and postal code, names the municipality inside it. Made-up names and numbers.
 */
class SupplyAddressCrossCheckTest {

    private final SupplyAddressCrossCheck crossCheck = new SupplyAddressCrossCheck();

    @Test
    void sameStreetAndPostalCodeButAnotherAreaLowersTheAreaToMediumAndNamesTheOther() {
        ExtractedBill bill = supplyAddress("ΕΘΝΙΚΗΣ ΑΝΤΙΣΤΑΣΕΩΣ 10", "55133", "ΘΕΣΣΑΛΟΝΙΚΗΣ", Confidence.HIGH,
                MailingAddress.of("ΕΘΝΙΚΗΣ ΑΝΤΙΣΤΑΣΕΩΣ 10", "55133", "ΚΑΛΑΜΑΡΙΑ"));

        SupplyAddressCrossCheck.Outcome outcome = crossCheck.check(bill);

        assertThat(outcome.bill().cityArea()).isEqualTo(ExtractedField.of("ΘΕΣΣΑΛΟΝΙΚΗΣ", Confidence.MEDIUM));
        assertThat(outcome.bill().toForm()).isEqualTo(bill.toForm());
        assertThat(outcome.issue()).contains(new ValidationIssue(FormField.CITY_AREA, IssueCode.AREA_DIFFERS_FROM_MAILING_ADDRESS, Map.of("otherArea", "ΚΑΛΑΜΑΡΙΑ")));
    }

    @Test
    void aLowAreaStaysLow() {
        ExtractedBill bill = supplyAddress("ΕΘΝΙΚΗΣ ΑΝΤΙΣΤΑΣΕΩΣ 10", "55133", "ΘΕΣΣΑΛΟΝΙΚΗΣ", Confidence.LOW,
                MailingAddress.of("ΕΘΝΙΚΗΣ ΑΝΤΙΣΤΑΣΕΩΣ 10", "55133", "ΚΑΛΑΜΑΡΙΑ"));

        SupplyAddressCrossCheck.Outcome outcome = crossCheck.check(bill);

        assertThat(outcome.bill().cityArea().confidence()).isEqualTo(Confidence.LOW);
        assertThat(outcome.issue()).isPresent();
    }

    @ParameterizedTest
    @CsvSource({
        // Case, accents, spaces and dots do not make another area, street or postal code.
        "ΑΓ.ΑΝΑΡΓΥΡΟΙ, Αγ. Ανάργυροι, ΔΟΚΙΜΗΣ 22, Δοκιμής 22, 135 61, 13561",
        "ΑΓ. ΑΝΑΡΓΥΡΟΙ, ΑΓ.ΑΝΑΡΓΥΡΟΙ, ΔΟΚΙΜΗΣ 22, ΔΟΚΙΜΗΣ  22, 13561, 135 61",
        // An abbreviation and the full word, and a name and its genitive.
        "ΑΓ. ΑΝΑΡΓΥΡΟΙ, ΑΓΙΟΙ ΑΝΑΡΓΥΡΟΙ, ΛΕΩΦ. ΔΗΜΟΚΡΑΤΙΑΣ 5, ΛΕΩΦΟΡΟΣ ΔΗΜΟΚΡΑΤΙΑΣ 5, 13561, 13561",
        "ΘΕΣΣΑΛΟΝΙΚΗΣ, ΘΕΣΣΑΛΟΝΙΚΗ, ΕΘΝΙΚΗΣ ΑΝΤΙΣΤΑΣΕΩΣ 10, ΕΘΝΙΚΗΣ ΑΝΤΙΣΤΑΣΕΩΣ 10, 55133, 55133"})
    void theSameAddressWrittenDifferentlyRaisesNothing(
            String supplyArea, String mailingArea, String supplyStreet, String mailingStreet, String supplyCode, String mailingCode) {
        ExtractedBill bill = supplyAddress(supplyStreet, supplyCode, supplyArea, Confidence.HIGH,
                MailingAddress.of(mailingStreet, mailingCode, mailingArea));

        SupplyAddressCrossCheck.Outcome outcome = crossCheck.check(bill);

        assertThat(outcome.issue()).isEmpty();
        assertThat(outcome.bill()).isEqualTo(bill);
    }

    @ParameterizedTest
    @CsvSource({
        // Another street or another postal code is another address: the mailing address is somewhere else.
        "ΕΘΝΙΚΗΣ ΑΝΤΙΣΤΑΣΕΩΣ 12, 55133",
        "ΕΘΝΙΚΗΣ ΑΝΤΙΣΤΑΣΕΩΣ 10, 55134",
        // A number never matches by its start: 1 is not 10.
        "ΕΘΝΙΚΗΣ ΑΝΤΙΣΤΑΣΕΩΣ 1, 55133",
        // One letter is too short to count as an abbreviation.
        "Ε ΑΝΤΙΣΤΑΣΕΩΣ 10, 55133"})
    void aDifferentAddressElsewhereRaisesNothing(String mailingStreet, String mailingCode) {
        ExtractedBill bill = supplyAddress("ΕΘΝΙΚΗΣ ΑΝΤΙΣΤΑΣΕΩΣ 10", "55133", "ΘΕΣΣΑΛΟΝΙΚΗΣ", Confidence.HIGH,
                MailingAddress.of(mailingStreet, mailingCode, "ΚΑΛΑΜΑΡΙΑ"));

        assertThat(crossCheck.check(bill).issue()).isEmpty();
    }

    @Test
    void aMailingAddressWithAMissingPartIsNotCompared() {
        ExtractedBill bill = supplyAddress("ΕΘΝΙΚΗΣ ΑΝΤΙΣΤΑΣΕΩΣ 10", "55133", "ΘΕΣΣΑΛΟΝΙΚΗΣ", Confidence.HIGH,
                MailingAddress.of("ΕΘΝΙΚΗΣ ΑΝΤΙΣΤΑΣΕΩΣ 10", null, "ΚΑΛΑΜΑΡΙΑ"));

        assertThat(crossCheck.check(bill).issue()).isEmpty();
    }

    @Test
    void withoutAMailingAddressNothingChanges() {
        ExtractedBill bill = new ExtractedBill(
                ExtractedField.of("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", Confidence.HIGH),
                ExtractedField.of("ΕΘΝΙΚΗΣ ΑΝΤΙΣΤΑΣΕΩΣ 10", Confidence.HIGH),
                ExtractedField.of("55133", Confidence.HIGH),
                ExtractedField.of("ΘΕΣΣΑΛΟΝΙΚΗΣ", Confidence.HIGH),
                ExtractedField.of("1 23456789-01 2", Confidence.HIGH));

        SupplyAddressCrossCheck.Outcome outcome = crossCheck.check(bill);

        assertThat(outcome.bill()).isEqualTo(bill);
        assertThat(outcome.issue()).isEmpty();
    }

    private static ExtractedBill supplyAddress(
            String street, String postalCode, String area, Confidence areaConfidence, MailingAddress mailing) {
        return new ExtractedBill(
                ExtractedField.of("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", Confidence.HIGH),
                ExtractedField.of(street, Confidence.HIGH),
                ExtractedField.of(postalCode, Confidence.HIGH),
                ExtractedField.of(area, areaConfidence),
                ExtractedField.of("1 23456789-01 2", Confidence.HIGH),
                Optional.of(mailing));
    }
}
