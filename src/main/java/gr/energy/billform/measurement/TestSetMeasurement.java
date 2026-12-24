package gr.energy.billform.measurement;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import gr.energy.billform.application.ExtractBillUseCase;
import gr.energy.billform.application.ExtractionException;
import gr.energy.billform.application.ExtractionFailure;
import gr.energy.billform.domain.BillReading;
import gr.energy.billform.domain.FormField;
import gr.energy.billform.validation.SupplyNumberValidator;
import gr.energy.billform.web.ApiExceptionHandler;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.LoggerFactory;
import org.springframework.http.ProblemDetail;

/**
 * Measures the test set (test-set/manifest.json): each file goes through the same path as an upload, and
 * what happened is stored as one result file per test-set file. The report judges those results against
 * the manifest afterwards, so changing an expectation never costs a model call.
 *
 * <p>Quota: a file whose result matches its current bytes is skipped unless {@code force}; at most
 * {@code limit} files that need the model are read per run; and the run stops at the first answer that
 * says the quota is used up or the service is unavailable, so the next run resumes there. That holds for
 * the second reading too: the user would keep the first reading, but stored as a result it would measure
 * the outage, not the setup. Files expected to fail before any model call always run: they cost nothing.
 */
final class TestSetMeasurement {

    /** Answers that say nothing about the file: stop, and read it on a later run. */
    private static final Set<ExtractionFailure> TRY_LATER = Set.of(
            ExtractionFailure.QUOTA_USED_UP, ExtractionFailure.UNAVAILABLE, ExtractionFailure.NOT_SET_UP);
    /** A bill value shorter than this could match unrelated log text (a 5-digit postal code, a latency). */
    private static final int SHORTEST_VALUE_SEARCHED = 6;

    /**
     * @param only  id prefixes to measure; empty for all
     * @param limit the most files needing the model to read in this run
     * @param force measure again even if a result exists
     */
    record Options(List<String> only, int limit, boolean force) {
    }

    interface Reading {
        BillReading read(byte[] upload);
    }

    /** The service, not the file, is why there is no result; the message says which call and why. */
    private static final class TryLater extends Exception {
        TryLater(String message) {
            super(message);
        }
    }

    private final Reading reading;
    private final ObjectMapper json;
    private final Path publicResults;
    private final Path privateResults;
    private final PrintStream out;

    TestSetMeasurement(Reading reading, ObjectMapper json, Path publicResults, Path privateResults, PrintStream out) {
        this.reading = reading;
        this.json = json;
        this.publicResults = publicResults;
        this.privateResults = privateResults;
        this.out = out;
    }

    static TestSetMeasurement of(ExtractBillUseCase extractBill, ObjectMapper json, Path testSet, Path results) {
        return new TestSetMeasurement(extractBill::extract, json, results.resolve("test-set"),
                testSet.resolve(TestSetManifest.PRIVATE).resolve("results"), System.out);
    }

    /** Where an entry's result is kept: private bills' results stay in the git-ignored private folder. */
    Path resultFile(TestSetManifest.Entry entry) {
        String name = entry.id().replace('/', '_') + ".json";
        return entry.isPrivate() ? privateResults.resolve(name) : publicResults.resolve(name);
    }

    /**
     * @param missingKey the API key variable that is not set, if any; needed only once a model file is due
     * @return a message saying why the run stopped early, or empty if it went through
     */
    Optional<String> run(TestSetManifest manifest, Options options, Map<String, String> setup, Optional<String> missingKey)
            throws IOException {
        int modelBudget = options.limit();
        for (TestSetManifest.Entry entry : manifest.entries()) {
            if (!options.only().isEmpty() && options.only().stream().noneMatch(entry.id()::startsWith)) {
                continue;
            }
            if (!Files.isRegularFile(entry.file())) {
                out.println(entry.id() + ": file not found, skipped (run tools/test-set/make_test_set.py for the generated ones)");
                continue;
            }
            byte[] bytes = Files.readAllBytes(entry.file());
            String sha256 = sha256(bytes);
            if (!options.force() && sha256.equals(storedSha256(entry))) {
                continue;
            }
            boolean needsModel = entry.expect().needsModel();
            if (needsModel && modelBudget <= 0) {
                continue;
            }
            if (needsModel && missingKey.isPresent()) {
                return Optional.of(missingKey.get() + " is not set; files that need the model were not read.");
            }
            Map<String, Object> result;
            try {
                result = measure(entry, bytes, setup);
            } catch (TryLater e) {
                return Optional.of(entry.id() + ": " + e.getMessage()
                        + " Nothing was stored for it; run again later to resume from here.");
            }
            result.put("sha256", sha256);
            write(entry, result);
            if (needsModel) {
                modelBudget--;
            }
        }
        return Optional.empty();
    }

    private Map<String, Object> measure(TestSetManifest.Entry entry, byte[] bytes, Map<String, String> setup) throws TryLater {
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        logs.start();
        root.addAppender(logs);
        long start = System.nanoTime();
        Map<String, Object> result;
        BillReading read = null;
        try {
            if (bytes.length == 0) {
                result = error(ApiExceptionHandler.emptyFileProblem());
            } else {
                read = reading.read(bytes);
                Optional<String> lost = read.secondReadingFailure().filter(TestSetMeasurement::saysTryLater);
                if (lost.isPresent()) {
                    throw new TryLater("the second reading failed (" + lost.get() + ").");
                }
                result = ResultRecord.of(entry.file().getFileName().toString(), setup, read,
                        Duration.ofNanos(System.nanoTime() - start).toMillis(), Optional.empty());
                result.put("outcome", "read");
                result.put("status", 200);
            }
        } catch (ExtractionException e) {
            if (entry.expect().needsModel() && saysTryLater(e.failure().name())) {
                throw new TryLater("the first reading failed (" + e.failure() + "): " + e.getMessage());
            }
            result = error(ApiExceptionHandler.readingProblem(e));
        } catch (RuntimeException e) {
            result = error(ApiExceptionHandler.readingProblem(e));
        } finally {
            root.detachAppender(logs);
            logs.stop();
        }
        Map<String, Object> stored = new LinkedHashMap<>();
        stored.put("id", entry.id());
        stored.put("category", entry.category());
        stored.put("measuredAt", Instant.now().toString());
        stored.put("setup", setup);
        stored.putAll(result);
        stored.put("logLinesWithBillValues", linesWithValues(logs.list, valuesToLookFor(entry, read)));
        out.println(entry.id() + ": " + summary(stored));
        return stored;
    }

    /** @param code the name of an {@link ExtractionFailure}, or another code */
    static boolean saysTryLater(String code) {
        return TRY_LATER.stream().anyMatch(failure -> failure.name().equals(code));
    }

    private static Map<String, Object> error(ProblemDetail problem) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("outcome", "error");
        result.put("status", problem.getStatus());
        result.put("code", problem.getProperties() == null ? null : problem.getProperties().get("code"));
        return result;
    }

    /** The bill's values as expected and as read; the supply number also as its bare digits. */
    private static List<String> valuesToLookFor(TestSetManifest.Entry entry, BillReading read) {
        List<String> values = new ArrayList<>(entry.expect().values().values());
        if (read != null) {
            for (FormField field : FormField.values()) {
                read.bill().field(field).value().ifPresent(values::add);
            }
        }
        List<String> searched = new ArrayList<>();
        for (String value : values) {
            searched.add(value.strip());
            SupplyNumberValidator.canonical(value).ifPresent(searched::add);
        }
        return searched.stream().filter(value -> value.length() >= SHORTEST_VALUE_SEARCHED).distinct().toList();
    }

    static int linesWithValues(List<ILoggingEvent> lines, List<String> values) {
        return (int) lines.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .filter(line -> line != null && values.stream().anyMatch(line::contains))
                .count();
    }

    private String storedSha256(TestSetManifest.Entry entry) throws IOException {
        Path file = resultFile(entry);
        return Files.exists(file) ? json.readTree(file.toFile()).path("sha256").asText("") : "";
    }

    private void write(TestSetManifest.Entry entry, Map<String, Object> result) throws IOException {
        Path file = resultFile(entry);
        Files.createDirectories(file.getParent());
        ObjectWriter writer = json.writerWithDefaultPrettyPrinter().with(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN);
        Files.writeString(file, writer.writeValueAsString(result) + System.lineSeparator());
    }

    /** No values: the outcome, the code or the number of calls. */
    @SuppressWarnings("unchecked")
    private static String summary(Map<String, Object> stored) {
        if ("error".equals(stored.get("outcome"))) {
            return "answered " + stored.get("status") + " " + stored.get("code");
        }
        Map<String, Object> total = (Map<String, Object>) stored.get("total");
        return "read with " + total.get("modelCalls") + " call(s), EUR " + total.get("costEur");
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java runtime has SHA-256", e);
        }
    }

    /** The stored results of the entries whose file still has the bytes that were measured. */
    Map<String, JsonNode> currentResults(TestSetManifest manifest) throws IOException {
        Map<String, JsonNode> results = new LinkedHashMap<>();
        for (TestSetManifest.Entry entry : manifest.entries()) {
            Path file = resultFile(entry);
            if (Files.exists(file) && Files.isRegularFile(entry.file())) {
                JsonNode result = json.readTree(file.toFile());
                if (result.path("sha256").asText("").equals(sha256(Files.readAllBytes(entry.file())))) {
                    results.put(entry.id(), result);
                }
            }
        }
        return results;
    }
}
