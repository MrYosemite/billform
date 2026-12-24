package gr.energy.billform.measurement;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import gr.energy.billform.application.BillReader;
import gr.energy.billform.application.DocumentPreprocessor;
import gr.energy.billform.application.ExtractBillUseCase;
import gr.energy.billform.application.ExtractionException;
import gr.energy.billform.application.UnreadableDocumentException;
import gr.energy.billform.application.UnsupportedDocumentException;
import gr.energy.billform.config.ModelProperties;
import gr.energy.billform.domain.BillReading;
import gr.energy.billform.extraction.BillExtractorFactory;
import gr.energy.billform.extraction.ModelProvider;
import gr.energy.billform.extraction.RetryingBillExtractor;
import gr.energy.billform.validation.FormValidator;
import gr.energy.billform.validation.SupplyAddressCrossCheck;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Reads every bill in the samples folder and writes one result file per bill. By default it uses the
 * app's own setup, as a user's upload does ({@link ExtractBillUseCase}). With {@code --compare} it reads
 * them instead with each of the settings of {@link ModelComparison}, one folder per setting, and writes
 * results/model_comparison.md; that spends three times the quota, so it is never the default.
 *
 * <p>By default it stops at the first bill that cannot be read, such as when the daily quota is used up,
 * and leaves that bill's earlier result file as it was. The comparison and the test set skip what they
 * have already measured, so a later run goes on where one stopped. Every stop is a line in
 * results/stopped-runs.txt, so the results do not hide how often the service failed.
 *
 * <p>With {@code --test-set} it measures test-set/manifest.json instead ({@link TestSetMeasurement}), with
 * {@code --limit=N} (files that need the model, default all), {@code --only=prefix,...} and {@code --force},
 * and writes results/test-set-report.md.
 */
@Component
@Profile("measure")
class MeasurementRunner implements ApplicationRunner, ExitCodeGenerator {

    private static final int COMPARED_ATTEMPTS = 2;
    private static final Set<String> BILL_EXTENSIONS = Set.of("pdf", "jpg", "jpeg", "png");

    private final ExtractBillUseCase extractBill;
    private final DocumentPreprocessor preprocessor;
    private final BillExtractorFactory extractors;
    private final FormValidator validator;
    private final ModelProperties model;
    private final Environment environment;
    private final ObjectMapper json;
    private final Path samples;
    private final Path results;
    private final Path referenceValues;
    private final Path testSet;
    private int exitCode;

    MeasurementRunner(ExtractBillUseCase extractBill, DocumentPreprocessor preprocessor, BillExtractorFactory extractors,
                      FormValidator validator, ModelProperties model, Environment environment, ObjectMapper json,
                      @Value("${app.measurement.samples}") Path samples,
                      @Value("${app.measurement.results}") Path results,
                      @Value("${app.measurement.reference-values}") Path referenceValues,
                      @Value("${app.measurement.test-set}") Path testSet) {
        this.extractBill = extractBill;
        this.preprocessor = preprocessor;
        this.extractors = extractors;
        this.validator = validator;
        this.model = model;
        this.environment = environment;
        this.json = json;
        this.samples = samples;
        this.results = results;
        this.referenceValues = referenceValues;
        this.testSet = testSet;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        if (args.containsOption("test-set")) {
            runTestSet(args);
            return;
        }
        boolean compare = args.containsOption("compare");
        Optional<String> missingKey = missingKey(compare);
        if (missingKey.isPresent()) {
            fail(missingKey.get() + " is not set. Put it in .env and load it with: set -a; source .env; set +a");
            return;
        }
        JsonNode reference = json.readTree(referenceValues.toFile());
        List<Path> bills = bills();
        if (compare) {
            compareModels(bills, reference, args.containsOption("force"));
        } else {
            readAll(bills, reference);
        }
    }

    private void compareModels(List<Path> bills, JsonNode reference, boolean force) throws IOException {
        ModelComparison comparison = new ModelComparison(json, results.resolve("comparison"), this::comparedReader, System.out);
        List<String> stopped = comparison.run(bills, reference, force);
        Path report = results.resolve("model_comparison.md");
        Files.writeString(report, comparison.render(bills));
        System.out.println("Wrote " + report);
        for (String message : stopped) {
            stopped(message);
        }
    }

    /** One setting on its own: the app's one retry, but no second reading, which would mix two models. */
    private ModelComparison.Reader comparedReader(ModelComparison.Setting setting) {
        Duration timeout = timeoutOf(setting.model());
        BillReader reader = new BillReader(
                new RetryingBillExtractor(extractors.create(ModelProvider.GEMINI, setting.model(), setting.thinking(), timeout),
                        COMPARED_ATTEMPTS, model.retryBackoff()),
                Optional.empty(), validator, new SupplyAddressCrossCheck());
        return new ModelComparison.Reader(upload -> reader.read(preprocessor.toPageImages(upload)),
                Map.of("reading", setting.model() + ", thinking " + setting.thinking() + ", one retry after "
                        + model.retryBackoff().toSeconds() + " s, " + timeout.toSeconds() + " s per call, no second reading"));
    }

    /** What the app gives this model: the second reader is slower and has a longer timeout than the first. */
    private Duration timeoutOf(String modelName) {
        return model.secondReadingIfSet()
                .filter(second -> second.name().equals(modelName))
                .map(ModelProperties.SecondReading::timeout)
                .orElse(model.timeout());
    }

    private void runTestSet(ApplicationArguments args) throws IOException {
        TestSetManifest manifest = TestSetManifest.load(testSet, json.readTree(referenceValues.toFile()), json);
        TestSetMeasurement measurement = TestSetMeasurement.of(extractBill, json, testSet, results);
        TestSetMeasurement.Options options = new TestSetMeasurement.Options(
                option(args, "only").map(only -> List.of(only.split(","))).orElse(List.of()),
                option(args, "limit").map(Integer::parseInt).orElse(Integer.MAX_VALUE),
                args.containsOption("force"));
        Optional<String> stopped = measurement.run(manifest, options, defaultSetup(), missingKey(false));
        Path report = results.resolve("test-set-report.md");
        Files.writeString(report, TestSetReport.render(manifest, measurement.currentResults(manifest), Instant.now().toString()));
        System.out.println("Wrote " + report);
        if (stopped.isPresent()) {
            stopped(stopped.get());
        }
    }

    /** Fails the run and keeps the reason next to the results: an id and a code, never a bill's value. */
    private void stopped(String message) throws IOException {
        fail(message);
        Files.writeString(results.resolve("stopped-runs.txt"), Instant.now() + " " + message + System.lineSeparator(),
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    private static Optional<String> option(ApplicationArguments args, String name) {
        List<String> values = args.getOptionValues(name);
        return values == null || values.isEmpty() ? Optional.empty() : Optional.of(values.get(0));
    }

    @Override
    public int getExitCode() {
        return exitCode;
    }

    /** Reads each bill with the app's own setup; stops at the first that could not be read. */
    private void readAll(List<Path> bills, JsonNode reference) throws IOException {
        Files.createDirectories(results);
        ObjectWriter writer = json.writerWithDefaultPrettyPrinter().with(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN);
        for (Path bill : bills) {
            String name = stem(bill);
            long start = System.nanoTime();
            BillReading result;
            try {
                result = extractBill.extract(Files.readAllBytes(bill));
            } catch (ExtractionException | UnsupportedDocumentException | UnreadableDocumentException e) {
                stopped(name + ": could not be read: " + e.getMessage() + " Nothing more was sent; its earlier result file is unchanged.");
                return;
            }
            long wallClockMs = Duration.ofNanos(System.nanoTime() - start).toMillis();
            Optional<JsonNode> expected = Optional.ofNullable(reference.get(name));
            Map<String, Object> record = ResultRecord.of(samples.getFileName().resolve(bill.getFileName()).toString(),
                    defaultSetup(), result, wallClockMs, expected);
            Path file = results.resolve(name + ".json");
            Files.writeString(file, writer.writeValueAsString(record) + System.lineSeparator());
            System.out.println("Wrote " + file + ": " + summary(record));
        }
    }

    private Map<String, String> defaultSetup() {
        Map<String, String> setup = new LinkedHashMap<>();
        setup.put("firstReading", model.name() + ", thinking " + level(model.effort()) + ", one retry after "
                + model.retryBackoff().toSeconds() + " s, " + model.timeout().toSeconds() + " s per call");
        setup.put("secondReading", model.secondReadingIfSet()
                .map(second -> second.name() + ", thinking " + level(second.effort()) + ", " + second.timeout().toSeconds()
                        + " s per call, only if a field is LOW or fails validation")
                .orElse("none"));
        return setup;
    }

    /** The first variable that is needed and not set: the default setup's providers, or Gemini's for the comparison. */
    private Optional<String> missingKey(boolean compare) {
        Set<ModelProvider> needed = new LinkedHashSet<>();
        if (compare) {
            needed.add(ModelProvider.GEMINI);
        } else {
            needed.add(model.provider());
            model.secondReadingIfSet().ifPresent(second -> needed.add(second.provider()));
        }
        return needed.stream()
                .map(ModelProvider::apiKeyVariable)
                .filter(variable -> environment.getProperty(variable, "").isBlank())
                .findFirst();
    }

    private List<Path> bills() throws IOException {
        try (Stream<Path> files = Files.list(samples)) {
            return files.filter(file -> BILL_EXTENSIONS.contains(extension(file))).sorted().toList();
        }
    }

    private void fail(String message) {
        System.err.println(message);
        exitCode = 1;
    }

    @SuppressWarnings("unchecked")
    static String summary(Map<String, Object> record) {
        Map<String, Object> total = (Map<String, Object>) record.get("total");
        StringBuilder line = new StringBuilder();
        if (record.get("accuracy") instanceof Map<?, ?> accuracy) {
            line.append(accuracy.get("correct")).append('/').append(accuracy.get("of")).append(" right, ");
        }
        return line.append(total.get("modelCalls")).append(" call(s), ")
                .append(total.get("wallClockMsIncludingRetriesAndWaits")).append(" ms, EUR ").append(total.get("costEur"))
                .toString();
    }

    private static String level(ModelProperties.Effort effort) {
        return effort.name().toLowerCase(Locale.ROOT);
    }

    static String stem(Path file) {
        String name = file.getFileName().toString();
        return name.substring(0, name.lastIndexOf('.'));
    }

    private static String extension(Path file) {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
