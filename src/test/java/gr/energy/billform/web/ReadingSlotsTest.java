package gr.energy.billform.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ReadingSlotsTest {

    private final ReadingSlots slots = new ReadingSlots(new UploadLimits(10, 2));

    @Test
    void eachUserHasTheirOwnSlots() {
        assertThat(slots.tryAcquire("operator")).isTrue();
        assertThat(slots.tryAcquire("operator")).isTrue();
        assertThat(slots.tryAcquire("operator")).isFalse();

        assertThat(slots.tryAcquire("admin")).isTrue();
    }

    @Test
    void aReleasedSlotCanBeTakenAgain() {
        slots.tryAcquire("operator");
        slots.tryAcquire("operator");
        slots.release("operator");

        assertThat(slots.tryAcquire("operator")).isTrue();
    }
}
