package gr.energy.billform.domain;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * The contract form as the user sees and submits it. Every value is plain text; a missing value is an
 * empty string, never null, so the form can always be rendered and compared.
 */
public record BillForm(
        String fullName,
        String streetAddress,
        String postalCode,
        String cityArea,
        String supplyNumber) {

    public BillForm {
        fullName = FieldText.normalize(fullName);
        streetAddress = FieldText.normalize(streetAddress);
        postalCode = FieldText.normalize(postalCode);
        cityArea = FieldText.normalize(cityArea);
        supplyNumber = FieldText.normalize(supplyNumber);
    }

    public String value(FormField field) {
        return switch (field) {
            case FULL_NAME -> fullName;
            case STREET_ADDRESS -> streetAddress;
            case POSTAL_CODE -> postalCode;
            case CITY_AREA -> cityArea;
            case SUPPLY_NUMBER -> supplyNumber;
        };
    }

    /**
     * The fields whose value differs from {@code other}, in form order. Both forms are normalized, so
     * spacing alone is not a change.
     */
    public Set<FormField> fieldsChangedFrom(BillForm other) {
        Set<FormField> changed = EnumSet.noneOf(FormField.class);
        for (FormField field : FormField.values()) {
            if (!value(field).equals(other.value(field))) {
                changed.add(field);
            }
        }
        return Collections.unmodifiableSet(changed);
    }
}
