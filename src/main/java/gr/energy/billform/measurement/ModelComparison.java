package gr.energy.billform.measurement;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import gr.energy.billform.application.ExtractionException;
import gr.energy.billform.domain.BillReading;
import gr.energy.billform.domain.FormField;
import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * Reads the same bills with each of three model settings, one result file per setting and bill
 * (results/comparison/), and sums them up in results/model_comparison.md. The summary is worked out from
 * the stored files alone, so every number in it can be checked against them.
 *
 * <p>A bill already measured with the same bytes and setup is skipped unless forced. When the service
 * says to try later, the rest of that setting waits for the next run, but the other settings go on: they
 * may use another model, with a quota of its own. An answer the app cannot use is a result, and is stored.
 */
final class ModelComparison {

    /** @param name the folder its results are kept in */
    record Setting(String name, String model, String thinking) {
    }

    interface Reading {
        BillReading read(byte[] upload);
    }

    /** @param setup how it reads, in words, stored with each result */
    record Reader(Reading reading, Map<String, String> setup) {
    }

    static final List<Setting> SETTINGS = List.of(
            new Setting("A_flash-3.8_medium", "gemini-3.8-flash", "medium"),
            new Setting("B_flash-3.8_low", "gemini-3.8-flash", "low"),
            new Setting("C_flash-lite-3.5_minimal", "gemini-3.5-flash-lite", "minimal"));

    private static final int COST_DECIMALS = 6;

    private final ObjectMapper json;
    private final Path folder;
    private final Function<Setting, Reader> readers;
    private final PrintStream out;

    ModelComparison(ObjectMapper json, Path folder, Function<Setting, Reader> readers, PrintStream out) {
        this.json = json;
        this.folder = folder;
        this.readers = readers;
        this.out = out;
    }

    /** @return one message for each setting that stopped early, saying at which bill and why */
    List<String> run(List<Path> bills, JsonNode reference, boolean force) throws IOException {
        List<String> stopped = new ArrayList<>();
        for (Setting setting : SETTINGS) {
            Reader reader = readers.apply(setting);
            for (Path bill : bills) {
                byte[] bytes = Files.readAllBytes(bill);
                String sha256 = TestSetMeasurement.sha256(bytes);
                if (!force && alreadyMeasured(resultFile(setting, bill), sha256, reader.setup())) {
                    continue;
                }
                Map<String, Object> record;
                long start = System.nanoTime();
                try {
                    BillReading reading = reader.reading().read(bytes);
                    record = ResultRecord.of(name(bill), reader.setup(), reading,
                            Duration.ofNanos(System.nanoTime() - start).toMillis(),
                            Optional.ofNullable(reference.get(MeasurementRunner.stem(bill))));
                } catch (ExtractionException e) {
                    if (TestSetMeasurement.saysTryLater(e.failure().name())) {
                        stopped.add(setting.name() + "/" + MeasurementRunner.stem(bill) + ": the reading failed (" + e.failure() + "): "
                                + e.getMessage() + " Nothing was stored for it; run again later to resume from here.");
                        break;
                    }
                    record = failed(name(bill), reader.setup(), e);
                }
                record.put("sha256", sha256);
                write(resultFile(setting, bill), record);
                out.println(setting.name() + "/" + MeasurementRunner.stem(bill) + ": "
                        + (Boolean.TRUE.equals(record.get("ok")) ? MeasurementRunner.summary(record) : "failed, " + record.get("failure")));
            }
        }
        return stopped;
    }

    private static String name(Path bill) {
        return bill.getParent().getFileName().resolve(bill.getFileName()).toString();
    }

    private Path resultFile(Setting setting, Path bill) {
        return folder.resolve(setting.name()).resolve(MeasurementRunner.stem(bill) + ".json");
    }

    private boolean alreadyMeasured(Path file, String sha256, Map<String, String> setup) throws IOException {
        if (!Files.exists(file)) {
            return false;
        }
        JsonNode stored = json.readTree(file.toFile());
        return stored.path("sha256").asText("").equals(sha256) && stored.path("setup").equals(json.valueToTree(setup));
    }

    private static Map<String, Object> failed(String bill, Map<String, String> setup, ExtractionException e) {
        Map<String, Object> record = new LinkedHashMap<>();
        record.put("bill", bill);
        record.put("readAt", Instant.now().toString());
        record.put("setup", setup);
        record.put("ok", false);
        record.put("failure", e.failure().name());
        record.put("message", e.getMessage());
        return record;
    }

    private void write(Path file, Map<String, Object> record) throws IOException {
        Files.createDirectories(file.getParent());
        ObjectWriter writer = json.writerWithDefaultPrettyPrinter().with(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN);
        Files.writeString(file, writer.writeValueAsString(record) + System.lineSeparator());
    }

    /** The stored results of these bills as Markdown; what has no current result is listed as not measured. */
    String render(List<Path> bills) throws IOException {
        StringBuilder settings = new StringBuilder();
        StringBuilder details = new StringBuilder();
        List<String> notMeasured = new ArrayList<>();
        List<String> days = new ArrayList<>();
        int measured = 0;
        for (Setting setting : SETTINGS) {
            List<JsonNode> results = new ArrayList<>();
            for (Path bill : bills) {
                String id = setting.name() + "/" + MeasurementRunner.stem(bill);
                Path file = resultFile(setting, bill);
                JsonNode result = Files.exists(file) ? json.readTree(file.toFile()) : json.missingNode();
                if (!result.path("sha256").asText("").equals(TestSetMeasurement.sha256(Files.readAllBytes(bill)))) {
                    notMeasured.add(id);
                    continue;
                }
                results.add(result);
                days.add(result.path("readAt").asText().substring(0, "yyyy-MM-dd".length()));
                details.append("| [").append(id).append("](comparison/").append(id).append(".json) | ").append(detail(result)).append(" |\n");
            }
            measured += results.size();
            settings.append("| ").append(setting.name()).append(" | ").append(setting.model()).append(", ").append(setting.thinking())
                    .append(" | ").append(totals(results, bills.size())).append(" |\n");
        }
        StringBuilder md = new StringBuilder("# Model comparison\n\n");
        md.append("Written from the files in `results/comparison/` (by `mvn spring-boot:run -Dspring-boot.run.profiles=measure")
                .append(" -Dspring-boot.run.arguments=--compare`). Measured ").append(measured).append(" of ")
                .append(SETTINGS.size() * bills.size()).append(" readings");
        if (!days.isEmpty()) {
            days.sort(null);
            String first = days.get(0);
            String last = days.get(days.size() - 1);
            md.append(", on ").append(first.equals(last) ? first : first + " to " + last).append(" (UTC)");
        }
        md.append(".\n\nEach setting reads each fictional sample bill at most once, so this is a very small sample: it shows whether a setting")
                .append(" can read these bills, what it costs and roughly how long it takes, not how accurate it is on real bills.")
                .append(" There is no second reading here. Runs that stopped because the service failed are in `stopped-runs.txt`.\n\n");
        md.append("## By setting\n\n| Setting | Model, thinking | Bills read | Fields right | Response time per bill | Failed attempts before an answer")
                .append(" | Average cost per bill |\n|---|---|---|---|---|---|---|\n").append(settings);
        md.append("\nResponse time is the successful call alone. A failed attempt has no known tokens or cost, so it is only counted.\n");
        md.append("\n## By bill\n\n| Result | Fields right | Wrong or missing | Response time | Time with retries and waits | Tokens in / out | Cost |\n")
                .append("|---|---|---|---|---|---|---|\n").append(details);
        md.append("\nOutput tokens include the model's thinking. Costs are the paid tier's prices, with their source and date in each file.\n");
        if (!notMeasured.isEmpty()) {
            md.append("\n## Not measured yet (").append(notMeasured.size()).append(")\n\n").append(String.join(", ", notMeasured)).append("\n");
        }
        return md.toString();
    }

    private static String totals(List<JsonNode> results, int bills) {
        List<JsonNode> read = results.stream().filter(result -> result.path("ok").asBoolean()).toList();
        if (read.isEmpty()) {
            return "0 of " + bills + " | | | | ";
        }
        int correct = read.stream().mapToInt(result -> result.path("accuracy").path("correct").asInt()).sum();
        int of = read.stream().mapToInt(result -> result.path("accuracy").path("of").asInt()).sum();
        int retries = read.stream().mapToInt(result -> result.path("readings").path(0).path("retries").asInt()).sum();
        BigDecimal cost = read.stream().map(result -> result.path("total").path("costEur").decimalValue()).reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(read.size()), COST_DECIMALS, RoundingMode.HALF_UP);
        String times = String.join(", ", read.stream().map(result -> seconds(result.path("readings").path(0).path("responseTimeMs").asLong())).toList());
        return read.size() + " of " + bills + " | " + correct + " of " + of + " | " + times + " | " + retries + " | EUR " + cost.toPlainString();
    }

    private static String detail(JsonNode result) {
        if (!result.path("ok").asBoolean()) {
            return "no usable answer (" + result.path("failure").asText() + ") | all | | | | ";
        }
        List<String> wrong = new ArrayList<>();
        for (FormField field : FormField.values()) {
            if (!result.path("fields").path(field.formName()).path("matchesReference").asBoolean()) {
                wrong.add(field.formName());
            }
        }
        JsonNode reading = result.path("readings").path(0);
        return result.path("accuracy").path("correct").asInt() + " of " + result.path("accuracy").path("of").asInt()
                + " | " + (wrong.isEmpty() ? "none" : String.join(", ", wrong))
                + " | " + seconds(reading.path("responseTimeMs").asLong())
                + " | " + seconds(result.path("total").path("wallClockMsIncludingRetriesAndWaits").asLong())
                + " | " + reading.path("tokens").path("input").asLong() + " / " + reading.path("tokens").path("output").asLong()
                + " | EUR " + result.path("total").path("costEur").decimalValue().setScale(COST_DECIMALS, RoundingMode.HALF_UP).toPlainString();
    }

    private static String seconds(long millis) {
        return String.format(Locale.ROOT, "%.1f s", millis / 1000.0);
    }
}
