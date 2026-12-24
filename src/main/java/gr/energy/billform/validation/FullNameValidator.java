package gr.energy.billform.validation;

import gr.energy.billform.domain.IssueCode;
import java.util.Optional;

/**
 * A holder's name is made of letters: a value with none, or with more digits than letters, is some other
 * number on the bill. A company name may hold a digit ("3Α ΕΜΠΟΡΙΚΗ ΑΕ"). An empty value passes: whether
 * it is required is not this check's business.
 */
public final class FullNameValidator implements FieldValidator {

    @Override
    public Optional<IssueCode> check(String value) {
        long letters = value.codePoints().filter(Character::isLetter).count();
        long digits = value.codePoints().filter(Character::isDigit).count();
        boolean isName = letters > 0 && digits <= letters;
        return value.isBlank() || isName ? Optional.empty() : Optional.of(IssueCode.FULL_NAME_NOT_A_NAME);
    }
}
