package gr.energy.billform.validation;

import gr.energy.billform.domain.IssueCode;
import java.util.Optional;

/**
 * One check on one form value. Validators only judge a value; they never change what the user sees,
 * which stays as printed on the bill or as typed.
 */
@FunctionalInterface
public interface FieldValidator {

    /**
     * @param value the field's text, empty when missing
     * @return why the value is not acceptable, or empty if it is
     */
    Optional<IssueCode> check(String value);
}
