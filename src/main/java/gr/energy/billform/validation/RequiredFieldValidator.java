package gr.energy.billform.validation;

import gr.energy.billform.domain.IssueCode;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Every field of the contract form must be filled in. A value counts as filled in when it has at least
 * one letter or digit, so a dash or a dot typed only to get past the form is reported as missing.
 */
public final class RequiredFieldValidator implements FieldValidator {

    private static final Pattern LETTER_OR_DIGIT = Pattern.compile("[\\p{L}\\p{N}]");

    @Override
    public Optional<IssueCode> check(String value) {
        return LETTER_OR_DIGIT.matcher(value).find() ? Optional.empty() : Optional.of(IssueCode.FIELD_REQUIRED);
    }
}
