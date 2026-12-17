package gr.energy.billform.application;

import gr.energy.billform.domain.Submission;
import gr.energy.billform.validation.SupplyNumberValidator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** A submission store for tests: keeps what is saved, lists it newest first. */
final class InMemorySubmissions implements SubmissionRepository {

    final List<Submission> saved = new ArrayList<>();

    @Override
    public void save(Submission submission) {
        saved.add(submission);
    }

    @Override
    public List<Submission> findAll() {
        return saved.stream().sorted(Comparator.comparing(Submission::submittedAt).reversed()).toList();
    }

    @Override
    public List<Submission> findBySupplyNumber(String supplyNumber) {
        Optional<String> wanted = SupplyNumberValidator.canonical(supplyNumber);
        return findAll().stream()
                .filter(submission -> wanted.isPresent() && SupplyNumberValidator.canonical(submission.form().supplyNumber()).equals(wanted))
                .toList();
    }

    @Override
    public List<Submission> findBySupplyNumbers(Set<String> canonicalNumbers) {
        return findAll().stream()
                .filter(submission -> SupplyNumberValidator.canonical(submission.form().supplyNumber())
                        .filter(canonicalNumbers::contains).isPresent())
                .toList();
    }
}
