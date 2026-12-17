package gr.energy.billform.domain;

import java.util.Map;
import gr.energy.billform.domain.IssueCode;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class BillReadingTest {

    private static final ExtractedBill EMPTY_BILL = new ExtractedBill(
            ExtractedField.notFound(), ExtractedField.notFound(), ExtractedField.notFound(),
            ExtractedField.notFound(), ExtractedField.notFound());

    @Test
    void needsAtLeastOneModelReading() {
        assertThatIllegalArgumentException().isThrownBy(() -> new BillReading(List.of(), EMPTY_BILL, List.of()));
    }

    @Test
    void keepsItsOwnCopyOfTheLists() {
        List<ExtractionResult> readings = new ArrayList<>(List.of(ExtractionResult.unmetered(EMPTY_BILL, "model", new TokenUsage(1, 1))));
        List<ValidationIssue> issues = new ArrayList<>();

        BillReading reading = new BillReading(readings, EMPTY_BILL, issues);
        readings.clear();
        issues.add(new ValidationIssue(FormField.FULL_NAME, IssueCode.FIELD_REQUIRED));

        assertThat(reading.readings()).hasSize(1);
        assertThat(reading.issues()).isEmpty();
    }

    @Test
    void anIssueGivesItsReasonInEnglishForApiClients() {
        assertThat(new ValidationIssue(FormField.CITY_AREA, IssueCode.AREA_DIFFERS_FROM_MAILING_ADDRESS, Map.of("otherArea", "ΚΑΛΑΜΑΡΙΑ"))
                .message()).isEqualTo("The mailing address on the bill has the same street and postal code but gives the area as "
                        + "ΚΑΛΑΜΑΡΙΑ. Check which one the contract needs.");
    }

    @Test
    void aMailingAddressKeepsItsTextNormalisedAndDropsBlankParts() {
        MailingAddress address = new MailingAddress(Optional.of(" ΑΙΟΛΟΥ\n8 "), Optional.of(" "), Optional.empty());

        assertThat(address.streetAddress()).contains("ΑΙΟΛΟΥ 8");
        assertThat(address.postalCode()).isEmpty();
        assertThat(address.isEmpty()).isFalse();
        assertThat(MailingAddress.of(null, "", " ").isEmpty()).isTrue();
    }

    @Test
    void theFieldsToCheckComeFromItsBillAndItsIssues() {
        BillReading reading = new BillReading(
                List.of(ExtractionResult.unmetered(EMPTY_BILL, "model", new TokenUsage(1, 1))),
                EMPTY_BILL.with(FormField.FULL_NAME, ExtractedField.of("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", Confidence.HIGH))
                        .with(FormField.STREET_ADDRESS, ExtractedField.of("ΑΙΟΛΟΥ 8", Confidence.HIGH))
                        .with(FormField.POSTAL_CODE, ExtractedField.of("105 51", Confidence.HIGH))
                        .with(FormField.CITY_AREA, ExtractedField.of("ΑΘΗΝΑ", Confidence.MEDIUM)),
                List.of(new ValidationIssue(FormField.CITY_AREA, IssueCode.AREA_DIFFERS_FROM_MAILING_ADDRESS, Map.of("otherArea", "ΚΑΛΑΜΑΡΙΑ"))));

        assertThat(reading.fieldsToCheck()).containsExactly(FormField.CITY_AREA, FormField.SUPPLY_NUMBER);
    }
}
