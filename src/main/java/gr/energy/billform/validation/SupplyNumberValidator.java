package gr.energy.billform.validation;

import gr.energy.billform.domain.IssueCode;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The supply number (αριθμός παροχής) that HEDNO (ΔΕΔΔΗΕ) assigns to a connection. Bills print it as
 * 1 + 8 + 2 digits, often followed by one more digit: "1 23456789-01 5" in HEDNO's own example. Some
 * print only the 11 digits ("1-98765432-09"). HEDNO identifies a supply by those first 11 digits:
 * its online services ask for "the first 11 digits of the supply number, without spaces or dashes"
 * and accept exactly 11 digits (apps.deddie.gr/LicensedElectricianCertification, read on 2026-12-11).
 *
 * <p>So spaces and dashes are ignored, and 11 or 12 digits are accepted; the canonical form is the first
 * 11. HEDNO publishes no rule for the 12th digit, so it is not checked. An empty value passes: whether it
 * is required is not this check's business.
 *
 * <p>The check is about shape only. Other numbers on a bill can have 11 or 12 digits too (one sample's
 * contract account has 12), so a wrong number copied as the supply number can pass it; the prompt's
 * description of the supply number is what guards against that mix-up.
 */
public final class SupplyNumberValidator implements FieldValidator {

    // Spaces and every kind of dash a PDF, a model or a keyboard may produce: the hyphen-minus, the
    // Unicode dashes (\p{Pd}: hyphen, non-breaking hyphen, en and em dash, ...) and the minus sign.
    private static final Pattern SPACES_AND_DASHES = Pattern.compile("[\\s\\p{Pd}\\u2212]+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern PRINTED_DIGITS = Pattern.compile("[0-9]{11,12}");
    private static final int CANONICAL_LENGTH = 11;

    /** The supply number as HEDNO's 11 digits; empty if the text is not a supply number. */
    public static Optional<String> canonical(String printed) {
        String digits = SPACES_AND_DASHES.matcher(printed).replaceAll("");
        if (!PRINTED_DIGITS.matcher(digits).matches()) {
            return Optional.empty();
        }
        return Optional.of(digits.substring(0, CANONICAL_LENGTH));
    }

    @Override
    public Optional<IssueCode> check(String value) {
        if (value.isBlank() || canonical(value).isPresent()) {
            return Optional.empty();
        }
        return Optional.of(IssueCode.SUPPLY_NUMBER_NOT_11_DIGITS);
    }
}
