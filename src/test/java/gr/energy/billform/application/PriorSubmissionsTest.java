package gr.energy.billform.application;

import static org.assertj.core.api.Assertions.assertThat;

import gr.energy.billform.domain.BillForm;
import gr.energy.billform.domain.Submission;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PriorSubmissionsTest {

    private static final BillForm FORM = new BillForm("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "ΑΙΟΛΟΥ 8", "105 51", "ΑΘΗΝΑ", "1 23456789-01 2");

    private final InMemorySubmissions repository = new InMemorySubmissions();
    private final PriorSubmissions prior = new PriorSubmissions(repository);

    @Test
    void theSameFiveFieldsAreAnExactDuplicateEvenWithOtherSpacing() {
        UUID earlier = saved(FORM, "2026-12-10T09:00:00Z");

        Optional<PriorSubmissions.Match> match = prior.find(
                new BillForm(" ΔΗΜΗΤΡΙΟΥ  ΕΛΕΝΗ", "ΑΙΟΛΟΥ 8 ", "105 51", "ΑΘΗΝΑ", "1 23456789-01 2"));

        assertThat(match).contains(new PriorSubmissions.Match(
                PriorSubmissions.Kind.DUPLICATE_SUBMISSION, earlier, Instant.parse("2026-12-10T09:00:00Z"), "ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ"));
    }

    @Test
    void theSameHolderWithTheNumbersPrintedOtherwiseIsStillAnExactDuplicate() {
        UUID earlier = saved(FORM, "2026-12-10T09:00:00Z");

        assertThat(prior.find(new BillForm("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "ΑΙΟΛΟΥ 8", "10551", "ΑΘΗΝΑ", "1-23456789-01")))
                .map(PriorSubmissions.Match::kind).contains(PriorSubmissions.Kind.DUPLICATE_SUBMISSION);
        assertThat(prior.find(FORM)).map(PriorSubmissions.Match::reference).contains(earlier);
    }

    @Test
    void rule1TheSameSupplyForAnotherHolderIsTheSofterWarningWithTheEarlierHolder() {
        UUID earlier = saved(new BillForm("ΔΟΚΙΜΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ", "ΑΙΟΛΟΥ 8", "105 51", "ΑΘΗΝΑ", "1 23456789-01"), "2026-12-10T09:00:00Z");

        assertThat(prior.find(FORM)).contains(new PriorSubmissions.Match(PriorSubmissions.Kind.SUPPLY_SUBMITTED_BEFORE, earlier,
                Instant.parse("2026-12-10T09:00:00Z"), "ΔΟΚΙΜΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ"));
    }

    @Test
    void rule2TheSameHolderWithAnotherSupplyIsNoMatch() {
        saved(new BillForm("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "ΠΑΤΗΣΙΩΝ 40", "104 34", "ΑΘΗΝΑ", "1 87654321-05 3"), "2026-12-10T09:00:00Z");

        assertThat(prior.find(FORM)).isEmpty();
    }

    @Test
    void rule3NamesakesInOneBuildingWithOtherSupplyNumbersAreNoMatch() {
        saved(new BillForm("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "ΑΙΟΛΟΥ 8", "105 51", "ΑΘΗΝΑ", "1 23456711-01 2"), "2026-12-10T09:00:00Z");

        assertThat(prior.find(FORM)).isEmpty();
    }

    @Test
    void rule4TheSameHolderAndStreetWithASupplyNumberOneDigitApartIsASimilarNumber() {
        UUID earlier = saved(new BillForm("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "ΑΙΟΛΟΥ 8", "105 51", "ΑΘΗΝΑ", "1 23456788-01 2"), "2026-12-10T09:00:00Z");

        assertThat(prior.find(FORM)).map(PriorSubmissions.Match::kind).contains(PriorSubmissions.Kind.SIMILAR_SUPPLY_NUMBER);
        assertThat(prior.find(FORM)).map(PriorSubmissions.Match::reference).contains(earlier);
    }

    @Test
    void rule4NeedsTheSameHolderAndTheSameStreet() {
        saved(new BillForm("ΔΟΚΙΜΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ", "ΑΙΟΛΟΥ 8", "105 51", "ΑΘΗΝΑ", "1 23456788-01 2"), "2026-12-10T09:00:00Z");
        saved(new BillForm("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "ΠΑΤΗΣΙΩΝ 40", "104 34", "ΑΘΗΝΑ", "1 23456787-01 2"), "2026-12-10T09:00:00Z");

        assertThat(prior.find(FORM)).isEmpty();
    }

    @Test
    void theNumbersOneDigitApartAreTheOtherDigitsAtEachPosition() {
        Set<String> variants = PriorSubmissions.oneDigitApart("1-23456789-01");

        assertThat(variants).hasSize(99).contains("02345678901", "12345678900").doesNotContain("12345678901");
        assertThat(PriorSubmissions.oneDigitApart("not a number")).isEmpty();
    }

    @Test
    void anExactDuplicateWinsOverANewerSubmissionForTheSameSupply() {
        UUID exact = saved(FORM, "2026-12-09T09:00:00Z");
        saved(new BillForm("ΔΟΚΙΜΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ", "ΑΙΟΛΟΥ 8", "105 51", "ΑΘΗΝΑ", "1 23456789-01 2"), "2026-12-11T09:00:00Z");

        assertThat(prior.find(FORM)).map(PriorSubmissions.Match::reference).contains(exact);
    }

    @Test
    void anotherSupplyIsNoMatch() {
        saved(new BillForm("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "ΑΙΟΛΟΥ 8", "105 51", "ΑΘΗΝΑ", "1 99999999-01 2"), "2026-12-10T09:00:00Z");

        assertThat(prior.find(FORM)).isEmpty();
    }

    private UUID saved(BillForm form, String at) {
        UUID id = UUID.randomUUID();
        repository.save(new Submission(id, Instant.parse(at), "operator", form, Optional.empty(), Set.of(), Optional.empty()));
        return id;
    }
}
