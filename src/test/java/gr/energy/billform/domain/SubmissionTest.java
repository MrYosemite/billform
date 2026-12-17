package gr.energy.billform.domain;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNoException;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SubmissionTest {

    private static final BillForm FORM = new BillForm("name", "street", "10563", "city", "123");

    @Test
    void formFilledByHandCannotHaveCorrectedFields() {
        assertThatIllegalArgumentException().isThrownBy(() -> new Submission(
                UUID.randomUUID(), Instant.now(), "operator", FORM, Optional.empty(), Set.of(FormField.POSTAL_CODE), Optional.empty()));
    }

    @Test
    void extractedFormCanHaveCorrectedFields() {
        assertThatNoException().isThrownBy(() -> new Submission(
                UUID.randomUUID(), Instant.now(), "operator", FORM, Optional.of(FORM), Set.of(FormField.POSTAL_CODE), Optional.empty()));
    }
}
