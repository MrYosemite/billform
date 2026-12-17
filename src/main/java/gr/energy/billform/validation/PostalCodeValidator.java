package gr.energy.billform.validation;

import gr.energy.billform.domain.IssueCode;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * A Greek postal code (Τ.Κ.) is 5 digits. Bills often print it with a space after the third digit
 * ("113 62"), so spaces are ignored. An empty value passes: whether it is required is not this check's
 * business.
 */
public final class PostalCodeValidator implements FieldValidator {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern FIVE_DIGITS = Pattern.compile("[0-9]{5}");

    /** The postal code as 5 digits, for comparing and checking; empty if the text is not a postal code. */
    public static Optional<String> canonical(String printed) {
        String digits = WHITESPACE.matcher(printed).replaceAll("");
        return FIVE_DIGITS.matcher(digits).matches() ? Optional.of(digits) : Optional.empty();
    }

    @Override
    public Optional<IssueCode> check(String value) {
        if (value.isBlank() || canonical(value).isPresent()) {
            return Optional.empty();
        }
        return Optional.of(IssueCode.POSTAL_CODE_NOT_5_DIGITS);
    }
}
