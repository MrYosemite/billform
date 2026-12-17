package gr.energy.billform.extraction;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import gr.energy.billform.application.ExtractionException;
import gr.energy.billform.application.ExtractionFailure;
import gr.energy.billform.domain.Confidence;
import gr.energy.billform.domain.ExtractedBill;
import gr.energy.billform.domain.ExtractedField;
import gr.energy.billform.domain.MailingAddress;
import java.util.Arrays;
import java.util.Optional;

/**
 * The JSON answer a model returns, in the shape of {@code prompts/bill-fields.schema.json}. It is kept
 * apart from the domain records so the domain stays free of JSON, and each field is read on its own and
 * leniently, so one odd field does not cost the user the other four:
 * <ul>
 *   <li>a missing field, or one of an unexpected shape, is "not found";</li>
 *   <li>a field given as plain text, without the value/confidence object, keeps its text with LOW confidence;</li>
 *   <li>an unknown or missing confidence is LOW.</li>
 * </ul>
 * The mailing address is read the same way; any shape but an object means the bill has none.
 * Only an answer that is not a JSON object at all is rejected.
 */
record ModelAnswer(
        Field fullName,
        Field streetAddress,
        Field postalCode,
        Field cityArea,
        Field supplyNumber,
        Address mailingAddress) {

    private static final ObjectReader READER = new ObjectMapper()
            .readerFor(ModelAnswer.class)
            .without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    record Field(String value, String confidence) {

        private static final Field NOT_FOUND = new Field(null, null);

        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        static Field from(JsonNode node) {
            if (isScalar(node)) {
                return new Field(node.asText(), null);
            }
            if (node.isObject()) {
                JsonNode confidence = node.path("confidence");
                return new Field(scalarText(node.path("value")), confidence.isTextual() ? confidence.asText() : null);
            }
            return NOT_FOUND;
        }

        ExtractedField toExtractedField() {
            return ExtractedField.of(value, toConfidence(confidence));
        }

        private static Confidence toConfidence(String text) {
            return Arrays.stream(Confidence.values())
                    .filter(level -> level.name().equalsIgnoreCase(text))
                    .findFirst()
                    .orElse(Confidence.LOW);
        }
    }

    record Address(String streetAddress, String postalCode, String cityArea) {

        private static final Address NONE = new Address(null, null, null);

        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        static Address from(JsonNode node) {
            if (!node.isObject()) {
                return NONE;
            }
            return new Address(
                    scalarText(node.path("streetAddress")), scalarText(node.path("postalCode")), scalarText(node.path("cityArea")));
        }

        MailingAddress toMailingAddress() {
            return MailingAddress.of(streetAddress, postalCode, cityArea);
        }
    }

    private static boolean isScalar(JsonNode node) {
        return node.isTextual() || node.isNumber();
    }

    private static String scalarText(JsonNode node) {
        return isScalar(node) ? node.asText() : null;
    }

    /**
     * @throws ExtractionException if the text is not a JSON object
     */
    static ModelAnswer parse(String json) {
        // The parser's messages quote the answer, which holds personal data: none of them is passed on.
        if (json.isBlank()) {
            throw new ExtractionException(ExtractionFailure.ANSWER_UNUSABLE, "The model's answer was empty.", false, null);
        }
        try {
            ModelAnswer answer = READER.readValue(json);
            if (answer == null) {
                throw new ExtractionException(ExtractionFailure.ANSWER_UNUSABLE, "The model's answer was empty.", false, null);
            }
            return answer;
        } catch (MismatchedInputException e) {
            throw new ExtractionException(ExtractionFailure.ANSWER_UNUSABLE, "The model's answer was not in the expected format.", false, null);
        } catch (JsonProcessingException e) {
            throw new ExtractionException(ExtractionFailure.ANSWER_UNUSABLE, "The model's answer was not valid JSON.", false, null);
        }
    }

    ExtractedBill toExtractedBill() {
        return new ExtractedBill(
                convert(fullName),
                convert(streetAddress),
                convert(postalCode),
                convert(cityArea),
                convert(supplyNumber),
                Optional.ofNullable(mailingAddress).map(Address::toMailingAddress));
    }

    private static ExtractedField convert(Field field) {
        return field == null ? ExtractedField.notFound() : field.toExtractedField();
    }
}
