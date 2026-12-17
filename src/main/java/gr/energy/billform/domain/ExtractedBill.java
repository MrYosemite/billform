package gr.energy.billform.domain;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * The five form fields as the model read them from one bill, each with its own confidence, and the
 * mailing address when the bill prints one apart from the supply address (used only for a cross-check).
 */
public record ExtractedBill(
        ExtractedField fullName,
        ExtractedField streetAddress,
        ExtractedField postalCode,
        ExtractedField cityArea,
        ExtractedField supplyNumber,
        Optional<MailingAddress> mailingAddress) {

    public ExtractedBill {
        Objects.requireNonNull(fullName, "fullName");
        Objects.requireNonNull(streetAddress, "streetAddress");
        Objects.requireNonNull(postalCode, "postalCode");
        Objects.requireNonNull(cityArea, "cityArea");
        Objects.requireNonNull(supplyNumber, "supplyNumber");
        mailingAddress = Objects.requireNonNull(mailingAddress, "mailingAddress").filter(address -> !address.isEmpty());
    }

    /** A bill without a separate mailing address. */
    public ExtractedBill(
            ExtractedField fullName,
            ExtractedField streetAddress,
            ExtractedField postalCode,
            ExtractedField cityArea,
            ExtractedField supplyNumber) {
        this(fullName, streetAddress, postalCode, cityArea, supplyNumber, Optional.empty());
    }

    public ExtractedField field(FormField field) {
        return switch (field) {
            case FULL_NAME -> fullName;
            case STREET_ADDRESS -> streetAddress;
            case POSTAL_CODE -> postalCode;
            case CITY_AREA -> cityArea;
            case SUPPLY_NUMBER -> supplyNumber;
        };
    }

    /** The same bill with one field replaced. */
    public ExtractedBill with(FormField field, ExtractedField value) {
        Objects.requireNonNull(value, "value");
        return new ExtractedBill(
                field == FormField.FULL_NAME ? value : fullName,
                field == FormField.STREET_ADDRESS ? value : streetAddress,
                field == FormField.POSTAL_CODE ? value : postalCode,
                field == FormField.CITY_AREA ? value : cityArea,
                field == FormField.SUPPLY_NUMBER ? value : supplyNumber,
                mailingAddress);
    }

    /** The same bill with another mailing address, or none. */
    public ExtractedBill withMailingAddress(Optional<MailingAddress> address) {
        return new ExtractedBill(fullName, streetAddress, postalCode, cityArea, supplyNumber, address);
    }

    /**
     * The fields the user should check before submitting, in form order: those read with LOW confidence
     * (a missing field always is) and those the issues name. The form highlights them; the app also reads
     * a bill a second time when its first reading has any.
     */
    public Set<FormField> fieldsToCheck(List<ValidationIssue> issues) {
        Objects.requireNonNull(issues, "issues");
        Set<FormField> fields = EnumSet.noneOf(FormField.class);
        for (FormField field : FormField.values()) {
            if (field(field).confidence() == Confidence.LOW) {
                fields.add(field);
            }
        }
        issues.forEach(issue -> fields.add(issue.field()));
        return Collections.unmodifiableSet(fields);
    }

    /** The form pre-filled with what the model found; fields it did not find are left empty. */
    public BillForm toForm() {
        return new BillForm(
                fullName.value().orElse(""),
                streetAddress.value().orElse(""),
                postalCode.value().orElse(""),
                cityArea.value().orElse(""),
                supplyNumber.value().orElse(""));
    }
}
