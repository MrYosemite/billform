package gr.energy.billform.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gr.energy.billform.domain.BillForm;
import gr.energy.billform.domain.FormField;
import gr.energy.billform.domain.Submission;
import gr.energy.billform.validation.FormValidator;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class SubmitFormUseCaseTest {

    private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");
    private static final BillForm FORM = new BillForm("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "ΑΙΟΛΟΥ 8", "105 51", "ΑΘΗΝΑ", "1 23456789-01 2");

    private final InMemorySubmissions repository = new InMemorySubmissions();
    private final List<Submission> saved = repository.saved;
    private final SubmitFormUseCase submitForm = new SubmitFormUseCase(
            FormValidator.standard(), repository, new PriorSubmissions(repository), Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void theFieldsTheUserChangedAreRecordedAndSaved() {
        BillForm extracted = new BillForm("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "ΑΙΟΛΟΥ 6", "10551", "ΚΑΛΑΜΑΡΙΑ", "1 23456789-01 2");

        Submission submission = submitForm.submit(FORM, Optional.of(extracted), false, "operator");

        assertThat(submission.correctedFields()).containsExactlyInAnyOrder(
                FormField.STREET_ADDRESS, FormField.POSTAL_CODE, FormField.CITY_AREA);
        assertThat(submission.submittedAt()).isEqualTo(NOW);
        assertThat(saved).containsExactly(submission);
    }

    @Test
    void spacingAloneIsNotACorrection() {
        BillForm extracted = new BillForm(" ΔΗΜΗΤΡΙΟΥ  ΕΛΕΝΗ", "ΑΙΟΛΟΥ 8 ", "105 51", "ΑΘΗΝΑ", "1 23456789-01 2");

        assertThat(submitForm.submit(FORM, Optional.of(extracted), false, "operator").correctedFields()).isEmpty();
    }

    @Test
    void aFormWithIssuesIsNotSaved() {
        BillForm invalid = new BillForm("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "ΑΙΟΛΟΥ 8", "1055", "ΑΘΗΝΑ", "1 23456789-01 2");

        assertThatThrownBy(() -> submitForm.submit(invalid, Optional.empty(), false, "operator")).isInstanceOf(InvalidFormException.class);
        assertThat(saved).isEmpty();
    }

    @Test
    void aRepeatOfAnEarlierSubmissionIsRefusedAndNotSaved() {
        Submission earlier = submitForm.submit(FORM, Optional.empty(), false, "operator");

        assertThatThrownBy(() -> submitForm.submit(FORM, Optional.empty(), false, "operator"))
                .isInstanceOfSatisfying(DuplicateSubmissionException.class, e -> {
                    assertThat(e.match().kind()).isEqualTo(PriorSubmissions.Kind.DUPLICATE_SUBMISSION);
                    assertThat(e.match().reference()).isEqualTo(earlier.id());
                });
        assertThat(saved).containsExactly(earlier);
    }

    @Test
    void rule1TheSameSupplyForAnotherHolderIsRefusedThenSavedOnConfirmationAndRecorded() {
        Submission earlier = submitForm.submit(FORM, Optional.empty(), false, "operator");
        BillForm otherHolder = new BillForm("ΔΟΚΙΜΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ", "ΑΙΟΛΟΥ 8", "105 51", "ΑΘΗΝΑ", "1 23456789-01 2");

        assertThatThrownBy(() -> submitForm.submit(otherHolder, Optional.empty(), false, "operator"))
                .isInstanceOfSatisfying(DuplicateSubmissionException.class,
                        e -> assertThat(e.match().kind()).isEqualTo(PriorSubmissions.Kind.SUPPLY_SUBMITTED_BEFORE));
        Submission confirmed = submitForm.submit(otherHolder, Optional.empty(), true, "operator");

        assertThat(confirmed.confirmedDuplicateOf()).contains(earlier.id());
    }

    @Test
    void rules2And3OtherSupplyNumbersSaveWithoutAnyConfirmation() {
        submitForm.submit(FORM, Optional.empty(), false, "operator");

        Submission sameHolderElsewhere = submitForm.submit(
                new BillForm("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "ΠΑΤΗΣΙΩΝ 40", "104 34", "ΑΘΗΝΑ", "1 87654321-05 3"), Optional.empty(), false, "operator");
        Submission namesakeNextDoor = submitForm.submit(
                new BillForm("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "ΑΙΟΛΟΥ 8", "105 51", "ΑΘΗΝΑ", "1 23456711-01 2"), Optional.empty(), false, "operator");

        assertThat(sameHolderElsewhere.confirmedDuplicateOf()).isEmpty();
        assertThat(namesakeNextDoor.confirmedDuplicateOf()).isEmpty();
        assertThat(saved).hasSize(3);
    }

    @Test
    void rule4ASupplyNumberOneDigitApartIsRefusedThenSavedOnConfirmationAndRecorded() {
        Submission earlier = submitForm.submit(FORM, Optional.empty(), false, "operator");
        BillForm typo = new BillForm("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "ΑΙΟΛΟΥ 8", "105 51", "ΑΘΗΝΑ", "1 23456788-01 2");

        assertThatThrownBy(() -> submitForm.submit(typo, Optional.empty(), false, "operator"))
                .isInstanceOfSatisfying(DuplicateSubmissionException.class,
                        e -> assertThat(e.match().kind()).isEqualTo(PriorSubmissions.Kind.SIMILAR_SUPPLY_NUMBER));
        Submission confirmed = submitForm.submit(typo, Optional.empty(), true, "operator");

        assertThat(confirmed.confirmedDuplicateOf()).contains(earlier.id());
    }

    @Test
    void aConfirmedRepeatIsSavedAndRecordsWhichSubmissionItRepeats() {
        Submission earlier = submitForm.submit(FORM, Optional.empty(), false, "operator");

        Submission repeat = submitForm.submit(FORM, Optional.empty(), true, "operator");

        assertThat(repeat.confirmedDuplicateOf()).contains(earlier.id());
        assertThat(saved).containsExactly(earlier, repeat);
    }

    /**
     * Each lookup waits until the other submit is looking too, or 300 ms: without the lock both would
     * look before either saved, and both would be saved.
     */
    @Test
    void twoSubmitsOfTheSameFormAtOnceSaveOnlyOne() throws Exception {
        CountDownLatch bothLooking = new CountDownLatch(2);
        SubmissionRepository slowLookups = new SubmissionRepository() {
            @Override
            public void save(Submission submission) {
                repository.save(submission);
            }

            @Override
            public List<Submission> findAll() {
                return repository.findAll();
            }

            @Override
            public List<Submission> findBySupplyNumber(String supplyNumber) {
                bothLooking.countDown();
                try {
                    bothLooking.await(300, TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return repository.findBySupplyNumber(supplyNumber);
            }

            @Override
            public List<Submission> findBySupplyNumbers(Set<String> canonicalNumbers) {
                return repository.findBySupplyNumbers(canonicalNumbers);
            }
        };
        SubmitFormUseCase concurrent = new SubmitFormUseCase(
                FormValidator.standard(), slowLookups, new PriorSubmissions(slowLookups), Clock.fixed(NOW, ZoneOffset.UTC));

        int refused = 0;
        try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
            List<Future<Submission>> submits = List.of(
                    threads.submit(() -> concurrent.submit(FORM, Optional.empty(), false, "operator")),
                    threads.submit(() -> concurrent.submit(FORM, Optional.empty(), false, "admin")));
            for (Future<Submission> submit : submits) {
                try {
                    submit.get(5, TimeUnit.SECONDS);
                } catch (ExecutionException e) {
                    assertThat(e.getCause()).isInstanceOf(DuplicateSubmissionException.class);
                    refused++;
                }
            }
        }

        assertThat(saved).hasSize(1);
        assertThat(refused).isEqualTo(1);
    }
}
