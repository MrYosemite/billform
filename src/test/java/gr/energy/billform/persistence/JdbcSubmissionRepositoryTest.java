package gr.energy.billform.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import gr.energy.billform.domain.BillForm;
import gr.energy.billform.domain.FormField;
import gr.energy.billform.domain.Submission;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.jdbc.DataJdbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** On an in-memory H2 with the real Flyway schema. */
@DataJdbcTest
@Import(JdbcSubmissionRepository.class)
class JdbcSubmissionRepositoryTest {

    private static final BillForm FORM = new BillForm("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "ΑΙΟΛΟΥ 8", "105 51", "ΑΘΗΝΑ", "1 23456789-01 2");

    @Autowired
    private JdbcSubmissionRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void aSubmissionIsSavedAndReadBackWhole() {
        BillForm extracted = new BillForm("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "ΑΙΟΛΟΥ 6", "105 51", "ΚΑΛΑΜΑΡΙΑ", "1 23456789-01 2");
        Submission submission = new Submission(UUID.randomUUID(), Instant.parse("2026-12-12T10:00:00Z"), "operator", FORM, Optional.of(extracted),
                Set.of(FormField.STREET_ADDRESS, FormField.CITY_AREA), Optional.empty());

        repository.save(submission);

        assertThat(repository.findAll()).containsExactly(submission);
    }

    @Test
    void aFormFilledByHandIsReadBackWithoutAProposal() {
        Submission submission = new Submission(UUID.randomUUID(), Instant.parse("2026-12-12T10:00:00Z"), "operator", FORM, Optional.empty(), Set.of(), Optional.empty());

        repository.save(submission);

        assertThat(repository.findAll()).containsExactly(submission);
    }

    @Test
    void submissionsAreListedNewestFirstAndAConfirmedDuplicateKeepsItsReference() {
        Submission older = new Submission(UUID.randomUUID(), Instant.parse("2026-12-10T10:00:00Z"), "operator", FORM, Optional.empty(), Set.of(), Optional.empty());
        Submission newer = new Submission(UUID.randomUUID(), Instant.parse("2026-12-12T10:00:00Z"), "operator", FORM, Optional.empty(), Set.of(),
                Optional.of(older.id()));
        repository.save(older);
        repository.save(newer);

        assertThat(repository.findAll()).containsExactly(newer, older);
        assertThat(jdbc.queryForObject("SELECT confirmed_duplicate FROM submission WHERE id = ?", Boolean.class, newer.id())).isTrue();
    }

    @Test
    void theSameSupplyIsFoundHoweverItsNumberIsPrinted() {
        Submission sameSupply = new Submission(UUID.randomUUID(), Instant.parse("2026-12-10T10:00:00Z"), "operator",
                new BillForm("ΔΟΚΙΜΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ", "ΠΑΡΑΔΕΙΓΜΑΤΟΣ 12", "113 62", "ΑΘΗΝΑ", "1-23456789-01"), Optional.empty(), Set.of(), Optional.empty());
        Submission otherSupply = new Submission(UUID.randomUUID(), Instant.parse("2026-12-11T10:00:00Z"), "operator",
                new BillForm("ΔΟΚΙΜΟΠΟΥΛΟΣ ΓΕΩΡΓΙΟΣ", "ΠΑΡΑΔΕΙΓΜΑΤΟΣ 12", "113 62", "ΑΘΗΝΑ", "1 99999999-01"), Optional.empty(), Set.of(), Optional.empty());
        repository.save(sameSupply);
        repository.save(otherSupply);

        assertThat(repository.findBySupplyNumber("1 23456789-01 2")).containsExactly(sameSupply);
    }

    @Test
    void theSupplyLookupUsesItsIndex() {
        String plan = jdbc.queryForObject(
                "EXPLAIN SELECT * FROM submission WHERE supply_number_normalized = '12345678901' ORDER BY created_at DESC", String.class);

        assertThat(plan).contains("SUBMISSION_SUPPLY_NUMBER_IDX");
    }
}
