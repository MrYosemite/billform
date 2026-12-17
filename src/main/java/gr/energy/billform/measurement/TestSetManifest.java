package gr.energy.billform.measurement;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import gr.energy.billform.domain.FormField;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The test set's files and what each should give (test-set/manifest.json, plus test-set/private/manifest.json
 * for real bills that are never committed). A file path is relative to the folder of its manifest.
 */
record TestSetManifest(List<Entry> entries) {

    static final String PRIVATE = "private/";

    /** What a file should give: field values, fields that should come out empty or flagged, or an error code. */
    record Expectation(Map<FormField, String> values, Set<FormField> absent, Optional<String> error, boolean notABill) {

        /** The answers a non-bill may also get: the model declining it, or answering with nothing usable. */
        static final Set<String> NOT_A_BILL_ERRORS = Set.of("MODEL_DECLINED", "MODEL_ANSWER_UNUSABLE");

        /** An expected error is found before any model call, so measuring it costs no quota. */
        boolean needsModel() {
            return error.isEmpty();
        }

        String describe() {
            if (error.isPresent()) {
                return "error " + error.get();
            }
            if (notABill) {
                return "not a bill";
            }
            return absent.isEmpty() ? "all 5 values" : "values; empty or flagged: " + String.join(", ", absent.stream().sorted()
                    .map(FormField::formName).toList());
        }
    }

    record Entry(String id, Path file, String category, String source, Expectation expect, String notes) {

        boolean isPrivate() {
            return id.startsWith(PRIVATE);
        }
    }

    /**
     * @param folder          the test-set folder
     * @param referenceValues samples/reference-values.json, which "valuesOf" names a bill of
     */
    static TestSetManifest load(Path folder, JsonNode referenceValues, ObjectMapper json) throws IOException {
        List<Entry> entries = new ArrayList<>(read(folder, "", referenceValues, json));
        Path privateFolder = folder.resolve(PRIVATE);
        if (Files.exists(privateFolder.resolve("manifest.json"))) {
            entries.addAll(read(privateFolder, PRIVATE, referenceValues, json));
        }
        return new TestSetManifest(List.copyOf(entries));
    }

    private static List<Entry> read(Path folder, String idPrefix, JsonNode referenceValues, ObjectMapper json) throws IOException {
        List<Entry> entries = new ArrayList<>();
        for (JsonNode node : json.readTree(folder.resolve("manifest.json").toFile()).path("entries")) {
            String id = idPrefix + required(node, "id");
            entries.add(new Entry(id, folder.resolve(required(node, "file")), required(node, "category"),
                    node.path("source").asText(""), expectation(id, node.path("expect"), referenceValues), node.path("notes").asText("")));
        }
        return entries;
    }

    private static Expectation expectation(String id, JsonNode expect, JsonNode referenceValues) {
        if (expect.hasNonNull("error")) {
            return new Expectation(Map.of(), Set.of(), Optional.of(expect.get("error").asText()), false);
        }
        if (expect.path("notABill").asBoolean(false)) {
            return new Expectation(Map.of(), EnumSet.allOf(FormField.class), Optional.empty(), true);
        }
        JsonNode values = expect.hasNonNull("valuesOf") ? referenceValues.path(expect.get("valuesOf").asText()) : expect.path("values");
        if (!values.isObject()) {
            throw new IllegalArgumentException("Test-set entry " + id + " has no expected values (valuesOf, values, error or notABill)");
        }
        Map<FormField, String> expected = new EnumMap<>(FormField.class);
        for (FormField field : FormField.values()) {
            if (values.hasNonNull(field.formName())) {
                expected.put(field, values.get(field.formName()).asText());
            }
        }
        Set<FormField> absent = EnumSet.noneOf(FormField.class);
        for (JsonNode name : expect.path("absent")) {
            absent.add(fieldNamed(id, name.asText()));
        }
        return new Expectation(Map.copyOf(expected), Set.copyOf(absent), Optional.empty(), false);
    }

    private static FormField fieldNamed(String id, String formName) {
        for (FormField field : FormField.values()) {
            if (field.formName().equals(formName)) {
                return field;
            }
        }
        throw new IllegalArgumentException("Test-set entry " + id + " names an unknown field: " + formName);
    }

    private static String required(JsonNode node, String name) {
        if (!node.hasNonNull(name)) {
            throw new IllegalArgumentException("A test-set entry has no " + name + ": " + node);
        }
        return node.get(name).asText();
    }
}
