package gr.energy.billform.application;

import gr.energy.billform.application.ExtractionFailure;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gr.energy.billform.domain.BillReading;
import gr.energy.billform.domain.Confidence;
import gr.energy.billform.domain.ExtractedBill;
import gr.energy.billform.domain.ExtractedField;
import gr.energy.billform.domain.ExtractionResult;
import gr.energy.billform.domain.FormField;
import gr.energy.billform.domain.ImageFormat;
import gr.energy.billform.domain.MailingAddress;
import gr.energy.billform.domain.PageImage;
import gr.energy.billform.domain.TokenUsage;
import gr.energy.billform.domain.ValidationIssue;
import gr.energy.billform.extraction.RetryingBillExtractor;
import gr.energy.billform.validation.FormValidator;
import gr.energy.billform.validation.SupplyAddressCrossCheck;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class BillReaderTest {

    private static final List<PageImage> PAGE = List.of(new PageImage(1, ImageFormat.JPEG, new byte[] {1}, 1, 1));
    private static final ExtractedBill CLEAR = bill(Confidence.HIGH, "105 51", "1 23456789-01 2");
    private static final ExtractedBill BETTER = bill(Confidence.HIGH, "105 52", "1 23456789-01 3");

    @Test
    void aClearFirstReadingIsTheOnlyOne() {
        Model first = new Model(CLEAR);
        Model second = new Model(BETTER);

        BillReading reading = reader(first, second).read(PAGE);

        assertThat(reading.readings()).hasSize(1);
        assertThat(reading.bill()).isEqualTo(CLEAR);
        assertThat(reading.issues()).isEmpty();
        assertThat(second.calls).isZero();
    }

    @Test
    void aLowFieldIsTakenFromTheSecondReadingAndTheClearOnesStay() {
        ExtractedBill lowCity = bill(Confidence.LOW, "105 51", "1 23456789-01 2");
        Model second = new Model(BETTER);

        BillReading reading = reader(new Model(lowCity), second).read(PAGE);

        assertThat(reading.readings()).extracting(ExtractionResult::bill).containsExactly(lowCity, BETTER);
        assertThat(reading.bill()).isEqualTo(lowCity.with(FormField.CITY_AREA, BETTER.cityArea()));
        assertThat(second.calls).isEqualTo(1);
    }

    @Test
    void aMissingFieldAsksForASecondReading() {
        ExtractedBill noPostalCode = CLEAR.with(FormField.POSTAL_CODE, ExtractedField.notFound());

        BillReading reading = reader(new Model(noPostalCode), new Model(BETTER)).read(PAGE);

        assertThat(reading.bill()).isEqualTo(CLEAR.with(FormField.POSTAL_CODE, BETTER.postalCode()));
    }

    @Test
    void aValueThatFailsValidationAsksForASecondReadingEvenWithHighConfidence() {
        BillReading reading = reader(new Model(bill(Confidence.HIGH, "105 51", "1 2345")), new Model(BETTER)).read(PAGE);

        assertThat(reading.bill()).isEqualTo(bill(Confidence.HIGH, "105 51", "1 23456789-01 3"));
    }

    /** The answer stored in results/ for the skewed copy of sample_1: a number as the name, with HIGH confidence. */
    @Test
    void aNumberReadAsTheNameAsksForASecondReadingEvenWithHighConfidence() {
        ExtractedBill numberAsName = CLEAR.with(FormField.FULL_NAME, ExtractedField.of("300000111222", Confidence.HIGH));
        Model second = new Model(CLEAR);

        BillReading reading = reader(new Model(numberAsName), second).read(PAGE);

        assertThat(second.calls).isEqualTo(1);
        assertThat(reading.bill()).isEqualTo(CLEAR);
    }

    @Test
    void aNumberReadAsTheNameIsHighlightedWhenTheSecondReadingFails() {
        ExtractedBill numberAsName = CLEAR.with(FormField.FULL_NAME, ExtractedField.of("300000111222", Confidence.HIGH));
        Model second = new Model(new ExtractionException(ExtractionFailure.UNAVAILABLE, "The model service returned an error (HTTP 503).", true, null));

        BillReading reading = reader(new Model(numberAsName), second).read(PAGE);

        assertThat(reading.fieldsToCheck()).containsExactly(FormField.FULL_NAME);
    }

    @Test
    void aClearFieldIsKeptEvenWhenTheSecondReadingLosesIt() {
        ExtractedBill lowCity = bill(Confidence.LOW, "105 51", "1 23456789-01 2");
        ExtractedBill secondWithoutPostalCode = BETTER.with(FormField.POSTAL_CODE, ExtractedField.notFound());

        BillReading reading = reader(new Model(lowCity), new Model(secondWithoutPostalCode)).read(PAGE);

        assertThat(reading.bill().postalCode()).isEqualTo(ExtractedField.of("105 51", Confidence.HIGH));
        assertThat(reading.bill().cityArea()).isEqualTo(BETTER.cityArea());
    }

    @Test
    void aDoubtfulFieldKeepsTheFirstValueWhenTheSecondReadingIsNoSurer() {
        ExtractedBill badSupplyNumber = bill(Confidence.HIGH, "105 51", "1 2345");
        ExtractedBill unsureSecond = BETTER.with(FormField.SUPPLY_NUMBER, ExtractedField.of("1 23456789-01 3", Confidence.LOW));

        BillReading reading = reader(new Model(badSupplyNumber), new Model(unsureSecond)).read(PAGE);

        assertThat(reading.bill().supplyNumber()).isEqualTo(ExtractedField.of("1 2345", Confidence.HIGH));
        assertThat(reading.issues()).extracting(ValidationIssue::field).containsExactly(FormField.SUPPLY_NUMBER);
    }

    @Test
    void aValueOnlyTheSecondReadingFoundIsTakenEvenIfItIsUnsure() {
        ExtractedBill noPostalCode = CLEAR.with(FormField.POSTAL_CODE, ExtractedField.notFound());
        ExtractedBill unsureSecond = BETTER.with(FormField.POSTAL_CODE, ExtractedField.of("105 52", Confidence.LOW));

        BillReading reading = reader(new Model(noPostalCode), new Model(unsureSecond)).read(PAGE);

        assertThat(reading.bill().postalCode()).isEqualTo(ExtractedField.of("105 52", Confidence.LOW));
    }

    @Test
    void mediumConfidenceAloneDoesNotAskForASecondReading() {
        Model second = new Model(BETTER);

        reader(new Model(bill(Confidence.MEDIUM, "105 51", "1 23456789-01 2")), second).read(PAGE);

        assertThat(second.calls).isZero();
    }

    @Test
    void whenTheSecondReadingFailsTheFirstStandsWithItsIssues() {
        ExtractedBill badSupplyNumber = bill(Confidence.HIGH, "105 51", "1 2345");
        Model second = new Model(new ExtractionException(ExtractionFailure.UNAVAILABLE, "The model service returned an error (HTTP 503).", true, null));

        BillReading reading = reader(new Model(badSupplyNumber), second).read(PAGE);

        assertThat(reading.readings()).hasSize(1);
        assertThat(reading.bill()).isEqualTo(badSupplyNumber);
        assertThat(reading.issues()).extracting(ValidationIssue::field).containsExactly(FormField.SUPPLY_NUMBER);
        assertThat(reading.secondReadingFailure()).contains("UNAVAILABLE");
        assertThat(second.calls).isEqualTo(1);
    }

    @Test
    void anUnexpectedFailureOfTheSecondReadingAlsoLeavesTheFirst() {
        ExtractedBill lowCity = bill(Confidence.LOW, "105 51", "1 23456789-01 2");
        BillExtractor broken = pages -> {
            throw new IllegalStateException("unexpected response shape");
        };

        BillReading reading = new BillReader(new Model(lowCity), Optional.of(broken), FormValidator.standard(), new SupplyAddressCrossCheck())
                .read(PAGE);

        assertThat(reading.readings()).hasSize(1);
        assertThat(reading.bill()).isEqualTo(lowCity);
        assertThat(reading.secondReadingFailure()).contains("UNEXPECTED");
    }

    @Test
    void withoutASecondReaderTheFirstReadingStands() {
        ExtractedBill low = bill(Confidence.LOW, "105 51", "1 23456789-01 2");

        BillReading reading = new BillReader(new Model(low), Optional.empty(), FormValidator.standard(), new SupplyAddressCrossCheck())
                .read(PAGE);

        assertThat(reading.bill()).isEqualTo(low);
    }

    @Test
    void aFailedFirstReadingIsPassedOn() {
        ExtractionException failure = new ExtractionException(ExtractionFailure.UNAVAILABLE, "The model service could not be reached.", true, null);

        assertThatThrownBy(() -> reader(new Model(failure), new Model(BETTER)).read(PAGE)).isSameAs(failure);
    }

    @Test
    void theSecondReadingsMailingAddressIsCrossCheckedWithTheMergedForm() {
        ExtractedBill withMailingAddress = BETTER.withMailingAddress(Optional.of(MailingAddress.of("ΑΙΟΛΟΥ 8", "105 51", "ΚΟΛΩΝΑΚΙ")));

        BillReading reading = reader(new Model(bill(Confidence.LOW, "105 51", "1 2345")), new Model(withMailingAddress)).read(PAGE);

        assertThat(reading.bill().cityArea().confidence()).isEqualTo(Confidence.MEDIUM);
        assertThat(reading.issues()).singleElement().satisfies(issue -> {
            assertThat(issue.field()).isEqualTo(FormField.CITY_AREA);
            assertThat(issue.message()).contains("ΚΟΛΩΝΑΚΙ");
        });
    }

    @Test
    void issuesComeInFieldOrder() {
        ExtractedBill bill = new ExtractedBill(
                ExtractedField.notFound(),
                ExtractedField.of("ΑΙΟΛΟΥ 8", Confidence.HIGH),
                ExtractedField.of("105 51", Confidence.HIGH),
                ExtractedField.of("ΑΘΗΝΑ", Confidence.HIGH),
                ExtractedField.of("1 2345", Confidence.HIGH),
                Optional.of(MailingAddress.of("ΑΙΟΛΟΥ 8", "10551", "ΚΟΛΩΝΑΚΙ")));

        BillReading reading = new BillReader(new Model(bill), Optional.empty(), FormValidator.standard(), new SupplyAddressCrossCheck())
                .read(PAGE);

        assertThat(reading.issues()).extracting(ValidationIssue::field)
                .containsExactly(FormField.FULL_NAME, FormField.CITY_AREA, FormField.SUPPLY_NUMBER);
    }

    @Test
    void aBillCostsAtMostThreeModelCallsWhenEverythingThatCanFailDoes() {
        ExtractionException unavailable = new ExtractionException(ExtractionFailure.UNAVAILABLE, "The model service returned an error (HTTP 503).", true, null);
        Model first = new Model(unavailable, unavailable, unavailable);
        Model second = new Model(unavailable, unavailable);
        BillReader reader = new BillReader(
                new RetryingBillExtractor(first, 2, Duration.ZERO), Optional.of(second),
                FormValidator.standard(), new SupplyAddressCrossCheck());

        assertThatThrownBy(() -> reader.read(PAGE)).isSameAs(unavailable);
        assertThat(first.calls + second.calls).isEqualTo(2);

        Model firstThenLow = new Model(unavailable, bill(Confidence.LOW, "105 51", "1 23456789-01 2"));
        BillReading reading = new BillReader(
                new RetryingBillExtractor(firstThenLow, 2, Duration.ZERO), Optional.of(second),
                FormValidator.standard(), new SupplyAddressCrossCheck()).read(PAGE);

        assertThat(firstThenLow.calls + second.calls).isEqualTo(2 + 1);
        assertThat(reading.readings()).singleElement().satisfies(firstReading -> assertThat(firstReading.attempts()).isEqualTo(2));
    }

    private static BillReader reader(Model first, Model second) {
        return new BillReader(first, Optional.of(second), FormValidator.standard(), new SupplyAddressCrossCheck());
    }

    private static ExtractedBill bill(Confidence cityConfidence, String postalCode, String supplyNumber) {
        return new ExtractedBill(
                ExtractedField.of("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", Confidence.HIGH),
                ExtractedField.of("ΑΙΟΛΟΥ 8", Confidence.HIGH),
                ExtractedField.of(postalCode, Confidence.HIGH),
                ExtractedField.of("ΑΘΗΝΑ", cityConfidence),
                ExtractedField.of(supplyNumber, Confidence.HIGH));
    }

    /** Gives each scripted outcome in turn: a bill to answer with or a failure to throw; the last one repeats. */
    private static final class Model implements BillExtractor {

        private final Deque<Object> outcomes;
        private int calls;

        Model(Object... outcomes) {
            this.outcomes = new ArrayDeque<>(Arrays.asList(outcomes));
        }

        @Override
        public ExtractionResult extract(List<PageImage> pages) {
            calls++;
            Object outcome = outcomes.size() > 1 ? outcomes.removeFirst() : outcomes.getFirst();
            if (outcome instanceof ExtractionException failure) {
                throw failure;
            }
            return ExtractionResult.unmetered((ExtractedBill) outcome, "test-model", new TokenUsage(100, 10));
        }
    }
}
