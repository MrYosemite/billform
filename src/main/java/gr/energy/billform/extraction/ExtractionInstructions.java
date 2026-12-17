package gr.energy.billform.extraction;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import gr.energy.billform.domain.PageImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * What every model adapter sends besides the pages: the system prompt and the JSON schema the answer
 * must follow. Both live in resource files so they can be read and changed without touching code, and
 * they name no provider, so a second adapter reuses them as they are. The schema is kept as JSON text:
 * a string cannot be changed by whoever reads it, and each adapter parses its own copy.
 *
 * @param systemPrompt the instructions for the model
 * @param answerSchema the JSON schema of the answer, as JSON text
 */
public record ExtractionInstructions(String systemPrompt, String answerSchema) {

    /** The user turn's closing request, after the pages. */
    static final String TASK = "Fill in the five fields from this bill.";

    private static final String PROMPT_RESOURCE = "prompts/bill-extraction.md";
    private static final String SCHEMA_RESOURCE = "prompts/bill-fields.schema.json";

    public ExtractionInstructions {
        Objects.requireNonNull(systemPrompt, "systemPrompt");
        Objects.requireNonNull(answerSchema, "answerSchema");
        if (systemPrompt.isBlank()) {
            throw new IllegalArgumentException("The system prompt must not be empty");
        }
        if (!isJsonObject(answerSchema)) {
            throw new IllegalArgumentException("The answer schema must be a JSON object");
        }
    }

    public static ExtractionInstructions fromClasspath() {
        return new ExtractionInstructions(read(PROMPT_RESOURCE), read(SCHEMA_RESOURCE));
    }

    /** The text sent just before a page's image, so the model can tell the pages apart. */
    static String pageLabel(PageImage page) {
        return "Page " + page.pageNumber();
    }

    private static boolean isJsonObject(String json) {
        try {
            return new ObjectMapper().readTree(json).isObject();
        } catch (JsonProcessingException e) {
            return false;
        }
    }

    private static String read(String resource) {
        try (InputStream in = ExtractionInstructions.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Missing resource " + resource);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read " + resource, e);
        }
    }
}
