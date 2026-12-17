package gr.energy.billform.domain;

import java.util.Map;
import gr.energy.billform.domain.IssueCode;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ExtractedBillTest {

    @Test
    void toFormFillsFoundValuesAndLeavesMissingOnesEmpty() {
        ExtractedBill bill = new ExtractedBill(
                ExtractedField.of("ΠΑΠΑΔΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ", Confidence.HIGH),
                ExtractedField.of("ΕΡΜΟΥ 12", Confidence.HIGH),
                ExtractedField.notFound(),
                ExtractedField.of("ΑΘΗΝΑ", Confidence.MEDIUM),
                ExtractedField.of("1 23456789-01", Confidence.LOW));

        BillForm form = bill.toForm();

        assertThat(form).isEqualTo(
                new BillForm("ΠΑΠΑΔΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ", "ΕΡΜΟΥ 12", "", "ΑΘΗΝΑ", "1 23456789-01"));
        assertThat(bill.field(FormField.SUPPLY_NUMBER).confidence()).isEqualTo(Confidence.LOW);
    }

    @Test
    void withReplacesOneFieldAndKeepsTheRest() {
        MailingAddress mailing = MailingAddress.of("ΑΙΟΛΟΥ 8", "105 51", "ΑΘΗΝΑ");
        ExtractedBill bill = new ExtractedBill(
                ExtractedField.of("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", Confidence.HIGH),
                ExtractedField.of("ΑΙΟΛΟΥ 8", Confidence.HIGH),
                ExtractedField.of("105 51", Confidence.HIGH),
                ExtractedField.of("ΑΘΗΝΑ", Confidence.HIGH),
                ExtractedField.of("1 23456789-01 2", Confidence.HIGH),
                Optional.of(mailing));

        ExtractedBill changed = bill.with(FormField.CITY_AREA, ExtractedField.of("ΑΘΗΝΑ", Confidence.MEDIUM));

        assertThat(changed.cityArea().confidence()).isEqualTo(Confidence.MEDIUM);
        assertThat(changed.toForm()).isEqualTo(bill.toForm());
        assertThat(changed.mailingAddress()).contains(mailing);
    }

    @Test
    void aMailingAddressWithNothingInItCountsAsNone() {
        ExtractedBill bill = new ExtractedBill(
                ExtractedField.notFound(), ExtractedField.notFound(), ExtractedField.notFound(),
                ExtractedField.notFound(), ExtractedField.notFound(),
                Optional.of(MailingAddress.of(null, " ", "")));

        assertThat(bill.mailingAddress()).isEmpty();
    }

    @Test
    void lowConfidenceAndIssuesMarkTheFieldsToCheckInFormOrder() {
        ExtractedBill bill = new ExtractedBill(
                ExtractedField.of("ΠΑΠΑΔΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ", Confidence.HIGH),
                ExtractedField.of("ΕΡΜΟΥ 12", Confidence.HIGH),
                ExtractedField.of("1055", Confidence.HIGH),
                ExtractedField.of("ΑΘΗΝΑ", Confidence.MEDIUM),
                ExtractedField.of("1 23456789-01", Confidence.LOW));
        List<ValidationIssue> issues = List.of(new ValidationIssue(FormField.POSTAL_CODE, IssueCode.POSTAL_CODE_NOT_5_DIGITS));

        assertThat(bill.fieldsToCheck(issues)).containsExactly(FormField.POSTAL_CODE, FormField.SUPPLY_NUMBER);
    }

    @Test
    void aMissingFieldIsAlwaysToCheckAndAFieldIsNamedOnceHoweverManyIssuesItHas() {
        ExtractedBill bill = new ExtractedBill(
                ExtractedField.notFound(),
                ExtractedField.of("ΕΡΜΟΥ 12", Confidence.HIGH),
                ExtractedField.of("105 63", Confidence.HIGH),
                ExtractedField.of("ΑΘΗΝΑ", Confidence.HIGH),
                ExtractedField.of("1 23456789-01", Confidence.HIGH));
        List<ValidationIssue> issues = List.of(
                new ValidationIssue(FormField.FULL_NAME, IssueCode.FIELD_REQUIRED),
                new ValidationIssue(FormField.CITY_AREA, IssueCode.AREA_DIFFERS_FROM_MAILING_ADDRESS, Map.of("otherArea", "ΚΑΛΑΜΑΡΙΑ")),
                new ValidationIssue(FormField.CITY_AREA, IssueCode.FIELD_REQUIRED));

        assertThat(bill.fieldsToCheck(issues)).containsExactly(FormField.FULL_NAME, FormField.CITY_AREA);
    }

    @Test
    void aClearValidBillHasNothingToCheck() {
        ExtractedBill bill = new ExtractedBill(
                ExtractedField.of("ΠΑΠΑΔΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ", Confidence.HIGH),
                ExtractedField.of("ΕΡΜΟΥ 12", Confidence.MEDIUM),
                ExtractedField.of("105 63", Confidence.HIGH),
                ExtractedField.of("ΑΘΗΝΑ", Confidence.HIGH),
                ExtractedField.of("1 23456789-01", Confidence.HIGH));

        assertThat(bill.fieldsToCheck(List.of())).isEmpty();
    }
}
