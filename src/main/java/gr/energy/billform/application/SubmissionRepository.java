package gr.energy.billform.application;

import gr.energy.billform.domain.Submission;
import java.util.List;
import java.util.Set;

/**
 * Stores submitted forms.
 */
public interface SubmissionRepository {

    void save(Submission submission);

    /** Every saved submission, newest first. */
    List<Submission> findAll();

    /** The submissions for the same supply (compared by its 11 digits), newest first; empty for an invalid number. */
    List<Submission> findBySupplyNumber(String supplyNumber);

    /** The submissions whose supply number is one of these canonical 11-digit numbers, newest first. */
    List<Submission> findBySupplyNumbers(Set<String> canonicalNumbers);
}
