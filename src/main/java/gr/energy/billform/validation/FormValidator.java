package gr.energy.billform.validation;

import gr.energy.billform.domain.BillForm;
import gr.energy.billform.domain.FormField;
import gr.energy.billform.domain.ValidationIssue;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Checks a whole form. Each field has a chain of validators that run in order; the first one that finds
 * a problem decides the field's issue, so an empty field is reported as missing and not also as badly
 * formatted. At most one issue per field.
 */
public final class FormValidator {

    private final Map<FormField, List<FieldValidator>> chains;

    public FormValidator(Map<FormField, List<FieldValidator>> chains) {
        this.chains = new EnumMap<>(FormField.class);
        Objects.requireNonNull(chains, "chains").forEach((field, validators) -> this.chains.put(field, List.copyOf(validators)));
    }

    /** Every field required; name, postal code and supply number also checked for their format. */
    public static FormValidator standard() {
        FieldValidator required = new RequiredFieldValidator();
        Map<FormField, List<FieldValidator>> chains = new EnumMap<>(FormField.class);
        for (FormField field : FormField.values()) {
            chains.put(field, List.of(required));
        }
        chains.put(FormField.FULL_NAME, List.of(required, new FullNameValidator()));
        chains.put(FormField.POSTAL_CODE, List.of(required, new PostalCodeValidator()));
        chains.put(FormField.SUPPLY_NUMBER, List.of(required, new SupplyNumberValidator()));
        return new FormValidator(chains);
    }

    /** The issues in field order; empty when the form is valid. */
    public List<ValidationIssue> validate(BillForm form) {
        List<ValidationIssue> issues = new ArrayList<>();
        for (FormField field : FormField.values()) {
            String value = form.value(field);
            chains.getOrDefault(field, List.of()).stream()
                    .map(validator -> validator.check(value))
                    .flatMap(Optional::stream)
                    .findFirst()
                    .ifPresent(code -> issues.add(new ValidationIssue(field, code)));
        }
        return List.copyOf(issues);
    }
}
