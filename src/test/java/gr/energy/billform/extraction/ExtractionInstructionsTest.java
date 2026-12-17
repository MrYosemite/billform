package gr.energy.billform.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import gr.energy.billform.domain.Confidence;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The schema file and the record that reads the answer must name the same fields, or answers get lost. */
class ExtractionInstructionsTest {

    private final ExtractionInstructions instructions = ExtractionInstructions.fromClasspath();
    private final JsonNode schema = parse(instructions.answerSchema());

    @Test
    void schemaRequiresExactlyTheFieldsTheAnswerRecordReads() {
        List<String> recordFields = Arrays.stream(ModelAnswer.class.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();

        assertThat(schema.path("required")).extracting(JsonNode::asText).containsExactlyElementsOf(recordFields);
        assertThat(schema.path("properties").fieldNames()).toIterable().containsExactlyElementsOf(recordFields);
    }

    @Test
    void schemaOffersExactlyTheDomainConfidenceLevels() {
        JsonNode levels = schema.at("/$defs/field/properties/confidence/enum");

        assertThat(levels).extracting(JsonNode::asText)
                .containsExactlyElementsOf(Arrays.stream(Confidence.values()).map(Enum::name).toList());
    }

    @Test
    void promptIsLoadedFromItsResourceFile() {
        assertThat(instructions.systemPrompt()).contains("Greek electricity bills");
    }

    @Test
    void blankPromptIsRejected() {
        assertThatThrownBy(() -> new ExtractionInstructions(" ", "{\"type\": \"object\"}"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not json", "[1, 2]"})
    void schemaThatIsNotAJsonObjectIsRejected(String schemaText) {
        assertThatThrownBy(() -> new ExtractionInstructions("prompt", schemaText))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static JsonNode parse(String json) {
        try {
            return new ObjectMapper().readTree(json);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}
