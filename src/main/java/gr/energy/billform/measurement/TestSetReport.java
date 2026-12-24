package gr.energy.billform.measurement;

import com.fasterxml.jackson.databind.JsonNode;
import gr.energy.billform.domain.FormField;
import gr.energy.billform.validation.PostalCodeValidator;
import gr.energy.billform.validation.SupplyNumberValidator;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Judges the stored test-set results against the manifest and writes results/test-set-report.md. The
 * report holds counts and codes, never a field's value, so it can list private bills by id.
 */
final class TestSetReport {

    enum Verdict { CORRECT, WRONG, MISSING }

    /** One field of one file, as judged. */
    record FieldResult(FormField field, Verdict verdict, String confidence, boolean highlighted) {

        /** Wrong, HIGH confidence, and nothing on the page tells the user to look: the case that slips through. */
        boolean confidentlyWrong() {
            return verdict == Verdict.WRONG && "HIGH".equals(confidence) && !highlighted;
        }

        /** A value the user should look at: wrong, or missing when one was expected. */
        boolean needsAttention() {
            return verdict != Verdict.CORRECT;
        }

        /** A right value flagged anyway. An expected empty field that is flagged is no false alarm. */
        boolean falseAlarm(boolean filled) {
            return verdict == Verdict.CORRECT && highlighted && filled;
        }
    }

    /** One file, as judged; fields is empty for a file expected to be refused. */
    record FileResult(TestSetManifest.Entry entry, JsonNode result, List<FieldResult> fields, int falseAlarms,
                      Optional<Boolean> errorHandledCleanly) {

        boolean crashed() {
            return "UNEXPECTED".equals(result.path("code").asText());
        }
    }

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final String DAY = "yyyy-MM-dd";

    private TestSetReport() {
    }

    static FileResult judge(TestSetManifest.Entry entry, JsonNode result) {
        TestSetManifest.Expectation expect = entry.expect();
        boolean refused = "error".equals(result.path("outcome").asText());
        String code = result.path("code").asText("");
        if (expect.error().isPresent()) {
            return new FileResult(entry, result, List.of(), 0, Optional.of(refused && expect.error().get().equals(code)));
        }
        List<FieldResult> fields = new ArrayList<>();
        int falseAlarms = 0;
        for (FormField field : FormField.values()) {
            boolean expectEmpty = expect.absent().contains(field);
            if (!expectEmpty && !expect.values().containsKey(field)) {
                continue; // The manifest says nothing about this field: not judged.
            }
            Optional<String> reference = Optional.ofNullable(expect.values().get(field));
            if (refused) {
                // The card says the bill was not read and the user fills the form in: every field is in front of them.
                boolean acceptedRefusal = expectEmpty || (expect.notABill() && TestSetManifest.Expectation.NOT_A_BILL_ERRORS.contains(code));
                fields.add(new FieldResult(field, acceptedRefusal ? Verdict.CORRECT : Verdict.MISSING, "", true));
                continue;
            }
            JsonNode read = result.path("fields").path(field.formName());
            String value = read.path("value").asText("").strip();
            boolean highlighted = read.path("highlighted").asBoolean(false);
            Verdict verdict;
            if (value.isEmpty()) {
                verdict = expectEmpty ? Verdict.CORRECT : Verdict.MISSING;
            } else {
                verdict = reference.isPresent() && same(field, value, reference.get()) ? Verdict.CORRECT : Verdict.WRONG;
            }
            FieldResult judged = new FieldResult(field, verdict, read.path("confidence").asText(""), highlighted);
            falseAlarms += judged.falseAlarm(!value.isEmpty()) ? 1 : 0;
            fields.add(judged);
        }
        return new FileResult(entry, result, List.copyOf(fields), falseAlarms, Optional.empty());
    }

    /**
     * Ignoring all spacing ("ΑΓ. ΑΝΑΡΓΥΡΟΙ" is "ΑΓ.ΑΝΑΡΓΥΡΟΙ"); a postal code or supply number by its digits, as
     * the duplicate check compares them.
     */
    static boolean same(FormField field, String read, String expected) {
        Optional<String> readDigits = canonical(field, read);
        Optional<String> expectedDigits = canonical(field, expected);
        if (readDigits.isPresent() && expectedDigits.isPresent()) {
            return readDigits.equals(expectedDigits);
        }
        return WHITESPACE.matcher(read).replaceAll("").equals(WHITESPACE.matcher(expected).replaceAll(""));
    }

    private static Optional<String> canonical(FormField field, String value) {
        return switch (field) {
            case POSTAL_CODE -> PostalCodeValidator.canonical(value);
            case SUPPLY_NUMBER -> SupplyNumberValidator.canonical(value);
            default -> Optional.empty();
        };
    }

    /** Field counts over a group of files. */
    private record Counts(int files, int correct, int wrong, int missing, int confidentlyWrong, int attention, int highlighted,
                          int falseAlarms) {

        static Counts of(List<FileResult> files) {
            int correct = 0, wrong = 0, missing = 0, confidentlyWrong = 0, attention = 0, highlighted = 0, falseAlarms = 0;
            for (FileResult file : files) {
                for (FieldResult field : file.fields()) {
                    correct += field.verdict() == Verdict.CORRECT ? 1 : 0;
                    wrong += field.verdict() == Verdict.WRONG ? 1 : 0;
                    missing += field.verdict() == Verdict.MISSING ? 1 : 0;
                    confidentlyWrong += field.confidentlyWrong() ? 1 : 0;
                    attention += field.needsAttention() ? 1 : 0;
                    highlighted += field.needsAttention() && field.highlighted() ? 1 : 0;
                }
                falseAlarms += file.falseAlarms();
            }
            return new Counts(files.size(), correct, wrong, missing, confidentlyWrong, attention, highlighted, falseAlarms);
        }
    }

    static String render(TestSetManifest manifest, Map<String, JsonNode> results, String generatedAt) {
        List<FileResult> judged = new ArrayList<>();
        List<String> notMeasured = new ArrayList<>();
        for (TestSetManifest.Entry entry : manifest.entries()) {
            JsonNode result = results.get(entry.id());
            if (result == null) {
                notMeasured.add(entry.id());
            } else {
                judged.add(judge(entry, result));
            }
        }
        List<FileResult> readFiles = judged.stream().filter(file -> file.entry().expect().needsModel()).toList();
        List<FileResult> refusalFiles = judged.stream().filter(file -> !file.entry().expect().needsModel()).toList();
        Counts all = Counts.of(readFiles);
        long confidentFiles = readFiles.stream().filter(file -> file.fields().stream().anyMatch(FieldResult::confidentlyWrong)).count();
        long clean = refusalFiles.stream().filter(file -> file.errorHandledCleanly().orElse(false)).count();
        long crashes = judged.stream().filter(FileResult::crashed).count();
        int logLines = judged.stream().mapToInt(file -> file.result().path("logLinesWithBillValues").asInt(0)).sum();
        int calls = readFiles.stream().mapToInt(file -> file.result().path("total").path("modelCalls").asInt(0)).sum();
        BigDecimal cost = readFiles.stream().map(file -> file.result().path("total").path("costEur").decimalValue())
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        StringBuilder md = new StringBuilder();
        md.append("# Test set report\n\n");
        md.append("Generated ").append(generatedAt).append(" from the stored results and `test-set/manifest.json`")
                .append(" (by `mvn spring-boot:run -Dspring-boot.run.profiles=measure -Dspring-boot.run.arguments=--test-set`).")
                .append(" Measured ").append(judged.size()).append(" of ").append(manifest.entries().size()).append(" files.")
                .append(measuredBetween(readFiles)).append(" No field values appear here.\n\n");
        judged.stream().filter(file -> file.result().has("setup") && file.entry().expect().needsModel()).reduce((a, b) -> b)
                .ifPresent(last -> last.result().get("setup").fields().forEachRemaining(setting ->
                        md.append("- ").append(setting.getKey()).append(": ").append(setting.getValue().asText()).append('\n')));
        md.append("\nA field is **correct** if it matches the expected value (spacing ignored; postal code and supply number by")
                .append(" their digits), or is empty where the manifest expects it empty. **Confidently wrong**: wrong, HIGH")
                .append(" confidence and not highlighted. **Highlighted**: of the wrong and missing values, those the page")
                .append(" marks for checking (a bill the model could not read counts as highlighted: the card says so).\n\n");

        md.append("## Key numbers\n\n| | |\n|---|---|\n");
        md.append("| Confidently wrong | **").append(all.confidentlyWrong()).append(" field(s) in ").append(confidentFiles).append(" file(s)** |\n");
        md.append("| Wrong or missing values highlighted | ").append(all.highlighted()).append(" of ").append(all.attention()).append(" |\n");
        md.append("| False alarms (right values highlighted) | ").append(all.falseAlarms()).append(" |\n");
        md.append("| Refused files answered with the expected code | ").append(clean).append(" of ").append(refusalFiles.size()).append(" |\n");
        md.append("| Crashes (UNEXPECTED) | ").append(crashes).append(" |\n");
        md.append("| Log lines holding a bill value | ").append(logLines).append(" |\n");
        md.append("| Model calls, cost | ").append(calls).append(", EUR ").append(cost.toPlainString()).append(" |\n\n");

        if (!readFiles.isEmpty()) {
            md.append("## Bills, by category\n\n");
            md.append("| Category | Files | Correct | Wrong | Missing | Confidently wrong | Highlighted | False alarms |\n");
            md.append("|---|---|---|---|---|---|---|---|\n");
            Map<String, List<FileResult>> byCategory = new LinkedHashMap<>();
            readFiles.forEach(file -> byCategory.computeIfAbsent(file.entry().category(), name -> new ArrayList<>()).add(file));
            byCategory.forEach((category, files) -> {
                Counts counts = Counts.of(files);
                md.append("| ").append(category).append(" | ").append(counts.files()).append(" | ").append(counts.correct())
                        .append(" | ").append(counts.wrong()).append(" | ").append(counts.missing()).append(" | ")
                        .append(counts.confidentlyWrong()).append(" | ").append(counts.highlighted()).append(" of ")
                        .append(counts.attention()).append(" | ").append(counts.falseAlarms()).append(" |\n");
            });
            md.append("\n## Bills, by file\n\n");
            md.append("| File | Expected | Outcome | Correct | Wrong | Missing | Confidently wrong | Not highlighted | Notes |\n");
            md.append("|---|---|---|---|---|---|---|---|---|\n");
            for (FileResult file : readFiles) {
                Counts counts = Counts.of(List.of(file));
                md.append("| ").append(file.entry().id()).append(" | ").append(file.entry().expect().describe()).append(" | ")
                        .append(outcome(file.result())).append(" | ").append(counts.correct()).append(" | ").append(counts.wrong())
                        .append(" | ").append(counts.missing()).append(" | ")
                        .append(names(file.fields().stream().filter(FieldResult::confidentlyWrong).toList())).append(" | ")
                        .append(names(file.fields().stream().filter(field -> field.needsAttention() && !field.highlighted()).toList()))
                        .append(" | ").append(file.entry().notes()).append(" |\n");
            }
        }
        if (!refusalFiles.isEmpty()) {
            md.append("\n## Files that should be refused\n\n| File | Expected | Answer | Clean |\n|---|---|---|---|\n");
            for (FileResult file : refusalFiles) {
                md.append("| ").append(file.entry().id()).append(" | ").append(file.entry().expect().error().orElseThrow())
                        .append(" | ").append(outcome(file.result())).append(" | ")
                        .append(file.errorHandledCleanly().orElse(false) ? "yes" : "**no**").append(" |\n");
            }
        }
        if (!notMeasured.isEmpty()) {
            md.append("\n## Not measured yet (").append(notMeasured.size()).append(")\n\n");
            md.append(String.join(", ", notMeasured)).append("\n");
        }
        return md.toString();
    }

    private static String outcome(JsonNode result) {
        return "error".equals(result.path("outcome").asText())
                ? result.path("status").asText() + " " + result.path("code").asText()
                : "read, " + result.path("total").path("modelCalls").asText() + " call(s)" + secondReading(result.path("total"));
    }

    /** Tells a second reading from a retry, which are both a second call. */
    private static String secondReading(JsonNode total) {
        if (total.has("secondReadingFailure")) {
            return ", second reading failed (" + total.path("secondReadingFailure").asText() + ")";
        }
        return total.path("secondReading").asBoolean() ? ", with a second reading" : "";
    }

    /** The first and last day (UTC) a file was read by the model. */
    private static String measuredBetween(List<FileResult> files) {
        List<String> days = files.stream().map(file -> file.result().path("measuredAt").asText(""))
                .filter(time -> time.length() >= DAY.length()).map(time -> time.substring(0, DAY.length())).sorted().toList();
        if (days.isEmpty()) {
            return "";
        }
        String first = days.get(0);
        String last = days.get(days.size() - 1);
        return " Read by the model on " + (first.equals(last) ? first : first + " to " + last) + " (UTC).";
    }

    private static String names(List<FieldResult> fields) {
        return fields.isEmpty() ? "" : String.join(", ", fields.stream().map(field -> field.field().formName()).toList());
    }
}
