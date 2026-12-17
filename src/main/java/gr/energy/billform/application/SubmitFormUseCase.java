package gr.energy.billform.application;

import gr.energy.billform.domain.BillForm;
import gr.energy.billform.domain.FormField;
import gr.energy.billform.domain.Submission;
import gr.energy.billform.domain.ValidationIssue;
import gr.energy.billform.validation.FormValidator;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Accepts the form the user corrected: checks it by the same rules as a reading, refuses a repeat of an
 * earlier submission unless the user confirms it, records which fields the user changed from what the
 * model proposed, and saves it.
 */
public final class SubmitFormUseCase {

    private static final Logger log = LoggerFactory.getLogger(SubmitFormUseCase.class);

    private final FormValidator validator;
    private final SubmissionRepository repository;
    private final PriorSubmissions priorSubmissions;
    private final Clock clock;
    /**
     * Makes the look for an earlier submission and the save one step, so two users who submit the same
     * bill at the same moment cannot both pass the check. A unique index cannot do it, since a confirmed
     * repeat is saved too. One lock for the whole app is enough for a demo on one server, where a
     * submission takes milliseconds; several servers would need a database lock instead. A
     * ReentrantLock, not synchronized: on Java 21, synchronized pins the virtual thread a request runs on.
     */
    private final Lock checkAndSave = new ReentrantLock();

    public SubmitFormUseCase(FormValidator validator, SubmissionRepository repository, PriorSubmissions priorSubmissions,
                             Clock clock) {
        this.validator = Objects.requireNonNull(validator, "validator");
        this.repository = Objects.requireNonNull(repository, "repository");
        this.priorSubmissions = Objects.requireNonNull(priorSubmissions, "priorSubmissions");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * @param form      the form as submitted
     * @param extracted        what the model proposed, or empty if the user filled the form by hand
     * @param confirmDuplicate the user was warned that the form repeats an earlier submission and submits anyway
     * @param submittedBy      the username of who entered the form
     * @throws InvalidFormException         if the form has issues; nothing is saved
     * @throws DuplicateSubmissionException if it repeats an earlier submission and is not confirmed; nothing is saved
     */
    public Submission submit(BillForm form, Optional<BillForm> extracted, boolean confirmDuplicate, String submittedBy) {
        List<ValidationIssue> issues = validator.validate(form);
        if (!issues.isEmpty()) {
            throw new InvalidFormException(issues);
        }
        Set<FormField> corrected = extracted.map(form::fieldsChangedFrom).orElse(Set.of());
        Submission submission;
        checkAndSave.lock();
        try {
            Optional<PriorSubmissions.Match> earlier = priorSubmissions.find(form);
            if (earlier.isPresent() && !confirmDuplicate) {
                // Who tried and what kind of match, never the values: repeated refusals by one user stand out.
                log.info("Submission refused as a repeat: by={} kind={} earlier={}",
                        submittedBy, earlier.get().kind(), earlier.get().reference());
                throw new DuplicateSubmissionException(earlier.get());
            }
            submission = new Submission(UUID.randomUUID(), clock.instant(), submittedBy, form, extracted, corrected,
                    earlier.map(PriorSubmissions.Match::reference));
            repository.save(submission);
        } finally {
            checkAndSave.unlock();
        }
        // Field names only, never values: this line is the accuracy data, without the personal data.
        log.info("Form submitted: id={} extracted={} correctedFields={} confirmedDuplicateOf={}",
                submission.id(), extracted.isPresent(), corrected, submission.confirmedDuplicateOf().orElse(null));
        return submission;
    }
}
