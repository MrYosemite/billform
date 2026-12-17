package gr.energy.billform.extraction;

import static gr.energy.billform.domain.Confidence.HIGH;
import static gr.energy.billform.domain.Confidence.LOW;
import static gr.energy.billform.domain.Confidence.MEDIUM;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gr.energy.billform.application.ExtractionException;
import gr.energy.billform.domain.ExtractedBill;
import gr.energy.billform.domain.ExtractedField;
import gr.energy.billform.domain.MailingAddress;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ModelAnswerTest {

    @Test
    void mapsEveryFieldWithItsConfidence() {
        ExtractedBill bill = ModelAnswer.parse("""
                {"fullName":      {"value": "ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ",  "confidence": "HIGH"},
                 "streetAddress": {"value": "ΑΙΟΛΟΥ 8",          "confidence": "MEDIUM"},
                 "postalCode":    {"value": "105 51",            "confidence": "HIGH"},
                 "cityArea":      {"value": "ΑΘΗΝΑ",             "confidence": "LOW"},
                 "supplyNumber":  {"value": "1 23456789-01 2",   "confidence": "HIGH"}}
                """).toExtractedBill();

        assertThat(bill).isEqualTo(new ExtractedBill(
                ExtractedField.of("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", HIGH),
                ExtractedField.of("ΑΙΟΛΟΥ 8", MEDIUM),
                ExtractedField.of("105 51", HIGH),
                ExtractedField.of("ΑΘΗΝΑ", LOW),
                ExtractedField.of("1 23456789-01 2", HIGH)));
    }

    @Test
    void readsTheMailingAddressPartByPart() {
        ExtractedBill bill = answerWithMailingAddress(
                "{\"streetAddress\": \"ΑΙΟΛΟΥ 8\", \"postalCode\": \"105 51\", \"cityArea\": null}");

        assertThat(bill.mailingAddress()).contains(MailingAddress.of("ΑΙΟΛΟΥ 8", "105 51", null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "\"ΑΙΟΛΟΥ 8, 105 51 ΑΘΗΝΑ\"", "[]", "{}"})
    void aMailingAddressThatIsNullEmptyOrNotAnObjectMeansNone(String mailingAddress) {
        assertThat(answerWithMailingAddress(mailingAddress).mailingAddress()).isEmpty();
    }

    @Test
    void anAnswerWithoutTheMailingAddressHasNone() {
        assertThat(answerWithPostalCode("{\"value\": \"105 51\", \"confidence\": \"HIGH\"}").mailingAddress()).isEmpty();
    }

    @Test
    void nullValueMeansNotFound() {
        ExtractedBill bill = answerWithPostalCode("{\"value\": null, \"confidence\": \"HIGH\"}");

        assertThat(bill.postalCode()).isEqualTo(ExtractedField.notFound());
    }

    @Test
    void fieldMissingFromTheAnswerMeansNotFoundAndKeepsTheOthers() {
        ExtractedBill bill = ModelAnswer.parse("{\"fullName\": {\"value\": \"ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ\", \"confidence\": \"HIGH\"}}")
                .toExtractedBill();

        assertThat(bill.fullName()).isEqualTo(ExtractedField.of("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", HIGH));
        assertThat(bill.supplyNumber()).isEqualTo(ExtractedField.notFound());
    }

    @Test
    void confidenceIgnoresCaseAndAnUnknownOrMissingLevelBecomesLow() {
        assertThat(answerWithPostalCode("{\"value\": \"105 51\", \"confidence\": \"high\"}").postalCode().confidence())
                .isEqualTo(HIGH);
        assertThat(answerWithPostalCode("{\"value\": \"105 51\", \"confidence\": \"CERTAIN\"}").postalCode().confidence())
                .isEqualTo(LOW);
        assertThat(answerWithPostalCode("{\"value\": \"105 51\"}").postalCode().confidence())
                .isEqualTo(LOW);
    }

    @Test
    void unknownPropertiesAreIgnored() {
        ExtractedBill bill = answerWithPostalCode("{\"value\": \"105 51\", \"confidence\": \"HIGH\", \"note\": \"x\"}");

        assertThat(bill.postalCode()).isEqualTo(ExtractedField.of("105 51", HIGH));
    }

    @Test
    void fieldGivenAsPlainTextKeepsItsTextWithLowConfidence() {
        ExtractedBill bill = answerWithPostalCode("\"105 51\"");

        assertThat(bill.postalCode()).isEqualTo(ExtractedField.of("105 51", LOW));
    }

    @Test
    void numberIsReadAsText() {
        ExtractedBill bill = answerWithPostalCode("{\"value\": 10551, \"confidence\": \"HIGH\"}");

        assertThat(bill.postalCode()).isEqualTo(ExtractedField.of("10551", HIGH));
    }

    @Test
    void fieldOfAnUnexpectedShapeIsNotFoundAndTheOthersAreKept() {
        ExtractedBill bill = ModelAnswer.parse("""
                {"fullName":     {"value": "ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", "confidence": "HIGH"},
                 "postalCode":   {"value": {"digits": "10551"}, "confidence": "HIGH"},
                 "cityArea":     ["ΑΘΗΝΑ"],
                 "supplyNumber": true}
                """).toExtractedBill();

        assertThat(bill.fullName()).isEqualTo(ExtractedField.of("ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ", HIGH));
        assertThat(bill.postalCode()).isEqualTo(ExtractedField.notFound());
        assertThat(bill.cityArea()).isEqualTo(ExtractedField.notFound());
        assertThat(bill.supplyNumber()).isEqualTo(ExtractedField.notFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "[1, 2]", "\"text\"", "Sorry, I cannot read this bill."})
    void textThatIsNotAJsonObjectIsRejectedWithoutRetry(String text) {
        assertThatThrownBy(() -> ModelAnswer.parse(text))
                .isInstanceOfSatisfying(ExtractionException.class, e -> assertThat(e.isRetryable()).isFalse());
    }

    @Test
    void errorSaysWhetherTheTextWasNotJsonOrJsonOfTheWrongShape() {
        assertThatThrownBy(() -> ModelAnswer.parse("Sorry, I cannot read this bill."))
                .hasMessage("The model's answer was not valid JSON.");
        assertThatThrownBy(() -> ModelAnswer.parse("[1, 2]"))
                .hasMessage("The model's answer was not in the expected format.");
    }

    @Test
    void rejectionDoesNotQuoteTheAnswerBecauseItHoldsPersonalData() {
        assertThatThrownBy(() -> ModelAnswer.parse("{\"fullName\": {\"value\": \"ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ"))
                .isInstanceOf(ExtractionException.class)
                .hasNoCause()
                .message().doesNotContain("ΔΗΜΗΤΡΙΟΥ");
    }

    private static ExtractedBill answerWithPostalCode(String postalCodeJson) {
        return ModelAnswer.parse("{\"postalCode\": " + postalCodeJson + "}").toExtractedBill();
    }

    private static ExtractedBill answerWithMailingAddress(String mailingAddress) {
        return ModelAnswer.parse("{\"fullName\": {\"value\": \"ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ\", \"confidence\": \"HIGH\"}, "
                + "\"mailingAddress\": " + mailingAddress + "}").toExtractedBill();
    }
}
