package gr.energy.billform.application;

import gr.energy.billform.domain.BillForm;
import gr.energy.billform.domain.Submission;
import gr.energy.billform.validation.PostalCodeValidator;
import gr.energy.billform.validation.SupplyNumberValidator;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Finds an earlier submission that a form repeats or may have mistyped. The supply number identifies a
 * supply and the name never does: every lookup is by supply number, so two people with the same name, or
 * one holder with several supplies, are never a repeat. Checked when a bill is read, to warn on its card,
 * and again on submit.
 */
public final class PriorSubmissions {

    /**
     * The same name, street and area (as normalized for every form) and the same postal code digits. The
     * supply number already matches by its digits, so printing differences ("105 51", "1-23...") don't count.
     */
    private static boolean sameHolderAndAddress(BillForm earlier, BillForm form) {
        return earlier.fullName().equals(form.fullName())
                && earlier.streetAddress().equals(form.streetAddress())
                && earlier.cityArea().equals(form.cityArea())
                && PostalCodeValidator.canonical(earlier.postalCode()).equals(PostalCodeValidator.canonical(form.postalCode()));
    }

    /** How a form repeats an earlier submission; each name is the code the page translates. */
    public enum Kind {
        /** All five fields equal, after the normalization every form gets. */
        DUPLICATE_SUBMISSION,
        /** The same supply number with another holder or address. */
        SUPPLY_SUBMITTED_BEFORE,
        /** The same holder and street with a supply number one digit apart: probably a typing mistake. */
        SIMILAR_SUPPLY_NUMBER
    }

    /** The earlier submission and its holder's name, which only an admin is shown. */
    public record Match(Kind kind, UUID reference, Instant submittedAt, String earlierHolder) {
    }

    private static final int DIGITS = 10;

    private final SubmissionRepository repository;

    public PriorSubmissions(SubmissionRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    /**
     * The newest exact duplicate if there is one, else the newest submission for the same supply, else the
     * newest one by the same holder at the same street whose supply number differs in one digit. An exact
     * duplicate has the same supply number, so one lookup by supply number finds the first two.
     */
    public Optional<Match> find(BillForm form) {
        List<Submission> sameSupply = repository.findBySupplyNumber(form.supplyNumber());
        Optional<Match> exact = sameSupply.stream()
                .filter(earlier -> sameHolderAndAddress(earlier.form(), form))
                .findFirst()
                .map(earlier -> match(Kind.DUPLICATE_SUBMISSION, earlier));
        if (exact.isPresent()) {
            return exact;
        }
        Optional<Match> sameNumber = sameSupply.stream().findFirst().map(earlier -> match(Kind.SUPPLY_SUBMITTED_BEFORE, earlier));
        if (sameNumber.isPresent()) {
            return sameNumber;
        }
        return repository.findBySupplyNumbers(oneDigitApart(form.supplyNumber())).stream()
                .filter(earlier -> earlier.form().fullName().equals(form.fullName())
                        && earlier.form().streetAddress().equals(form.streetAddress()))
                .findFirst()
                .map(earlier -> match(Kind.SIMILAR_SUPPLY_NUMBER, earlier));
    }

    private static Match match(Kind kind, Submission earlier) {
        return new Match(kind, earlier.id(), earlier.submittedAt(), earlier.form().fullName());
    }

    /**
     * Every number of the same length that differs from this one in exactly one digit (99 for 11 digits), so
     * the near-miss check is a lookup by supply number too. Empty for an invalid number.
     */
    static Set<String> oneDigitApart(String supplyNumber) {
        return SupplyNumberValidator.canonical(supplyNumber).map(digits -> {
            Set<String> variants = new HashSet<>();
            for (int position = 0; position < digits.length(); position++) {
                for (char digit = '0'; digit < '0' + DIGITS; digit++) {
                    if (digit != digits.charAt(position)) {
                        variants.add(digits.substring(0, position) + digit + digits.substring(position + 1));
                    }
                }
            }
            return Set.copyOf(variants);
        }).orElse(Set.of());
    }
}
