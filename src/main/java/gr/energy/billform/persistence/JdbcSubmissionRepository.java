package gr.energy.billform.persistence;

import gr.energy.billform.application.SubmissionRepository;
import gr.energy.billform.domain.BillForm;
import gr.energy.billform.domain.FormField;
import gr.energy.billform.domain.Submission;
import gr.energy.billform.validation.SupplyNumberValidator;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.jdbc.core.JdbcAggregateTemplate;
import org.springframework.stereotype.Component;

/**
 * Stores submissions in the database (embedded H2 in this demo; PostgreSQL in production would sit behind
 * the same port). The rows hold personal data: nothing from them is logged.
 */
@Component
class JdbcSubmissionRepository implements SubmissionRepository {

    private static final String SEPARATOR = ",";

    private final SubmissionRows rows;
    private final JdbcAggregateTemplate jdbc;

    JdbcSubmissionRepository(SubmissionRows rows, JdbcAggregateTemplate jdbc) {
        this.rows = Objects.requireNonNull(rows, "rows");
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    /** Inserted, never updated: the id is set by the app, so a plain save would try an update. */
    @Override
    public void save(Submission submission) {
        jdbc.insert(toRow(submission));
    }

    @Override
    public List<Submission> findAll() {
        return rows.findAllByOrderByCreatedAtDesc().stream().map(JdbcSubmissionRepository::toSubmission).toList();
    }

    @Override
    public List<Submission> findBySupplyNumber(String supplyNumber) {
        return SupplyNumberValidator.canonical(supplyNumber)
                .map(normalized -> rows.findBySupplyNumberNormalizedOrderByCreatedAtDesc(normalized).stream()
                        .map(JdbcSubmissionRepository::toSubmission)
                        .toList())
                .orElse(List.of());
    }

    @Override
    public List<Submission> findBySupplyNumbers(Set<String> canonicalNumbers) {
        if (canonicalNumbers.isEmpty()) {
            return List.of();
        }
        return rows.findBySupplyNumberNormalizedInOrderByCreatedAtDesc(canonicalNumbers).stream()
                .map(JdbcSubmissionRepository::toSubmission)
                .toList();
    }

    private static SubmissionRow toRow(Submission submission) {
        BillForm form = submission.form();
        Optional<BillForm> extracted = submission.extracted();
        String normalized = SupplyNumberValidator.canonical(form.supplyNumber())
                .orElseThrow(() -> new IllegalArgumentException("A submitted form has a valid supply number"));
        return new SubmissionRow(submission.id(), submission.submittedAt(), submission.submittedBy(),
                form.fullName(), form.streetAddress(), form.postalCode(), form.cityArea(), form.supplyNumber(), normalized,
                extracted.map(BillForm::fullName).orElse(null),
                extracted.map(BillForm::streetAddress).orElse(null),
                extracted.map(BillForm::postalCode).orElse(null),
                extracted.map(BillForm::cityArea).orElse(null),
                extracted.map(BillForm::supplyNumber).orElse(null),
                submission.correctedFields().stream().sorted().map(FormField::name).collect(Collectors.joining(SEPARATOR)),
                submission.confirmedDuplicateOf().isPresent(),
                submission.confirmedDuplicateOf().orElse(null));
    }

    private static Submission toSubmission(SubmissionRow row) {
        BillForm form = new BillForm(row.fullName(), row.streetAddress(), row.postalCode(), row.cityArea(), row.supplyNumber());
        Optional<BillForm> extracted = row.extractedSupplyNumber() == null && row.extractedFullName() == null
                ? Optional.empty()
                : Optional.of(new BillForm(row.extractedFullName(), row.extractedStreetAddress(), row.extractedPostalCode(),
                        row.extractedCityArea(), row.extractedSupplyNumber()));
        return new Submission(row.id(), row.createdAt(), row.submittedBy(), form, extracted, correctedFields(row.correctedFields()),
                Optional.ofNullable(row.confirmedDuplicateOf()));
    }

    private static Set<FormField> correctedFields(String stored) {
        Set<FormField> fields = EnumSet.noneOf(FormField.class);
        Arrays.stream(stored.split(SEPARATOR)).filter(name -> !name.isBlank()).map(FormField::valueOf).forEach(fields::add);
        return fields;
    }
}
