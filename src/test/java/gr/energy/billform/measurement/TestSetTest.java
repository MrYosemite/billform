package gr.energy.billform.measurement;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import gr.energy.billform.application.ExtractionException;
import gr.energy.billform.application.ExtractionFailure;
import gr.energy.billform.application.UnsupportedDocumentException;
import gr.energy.billform.domain.BillReading;
import gr.energy.billform.domain.Confidence;
import gr.energy.billform.domain.CostBreakdown;
import gr.energy.billform.domain.ExtractedBill;
import gr.energy.billform.domain.ExtractedField;
import gr.energy.billform.domain.ExtractionResult;
import gr.energy.billform.domain.FormField;
import gr.energy.billform.domain.TokenUsage;
import gr.energy.billform.domain.UsageMetrics;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class TestSetTest {

    private static final Logger log = LoggerFactory.getLogger(TestSetTest.class);
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();
    private static final String REFERENCE = """
            {"bill_a": {"fullName": "ΥΠΟΘΕΤΙΚΗ ΜΑΡΙΑ", "streetAddress": "ΔΟΚΙΜΗΣ 22", "postalCode": "13561",
                        "cityArea": "ΑΓ.ΑΝΑΡΓΥΡΟΙ", "supplyNumber": "1-98765432-09"}}""";
    private static final Map<String, String> SETUP = Map.of("firstReading", "test-model");

    @TempDir
    Path folder;

    private Path testSet;
    private JsonNode reference;
    private final List<String> read = new ArrayList<>();
    private final ByteArrayOutputStream console = new ByteArrayOutputStream();

    @BeforeEach
    void testSetWithBillsAndRefusals() throws IOException {
        testSet = folder.resolve("test-set");
        Files.createDirectories(testSet.resolve("private"));
        reference = JSON.readTree(REFERENCE);
        Files.writeString(testSet.resolve("manifest.json"), """
                {"entries": [
                  {"id": "a/blur", "file": "blur.png", "category": "blur", "expect": {"valuesOf": "bill_a"}},
                  {"id": "a/corner", "file": "corner.png", "category": "corner-cut", "expect": {"valuesOf": "bill_a", "absent": ["fullName"]}},
                  {"id": "a/dark", "file": "dark.png", "category": "dark", "expect": {"valuesOf": "bill_a"}},
                  {"id": "negative/empty", "file": "empty.pdf", "category": "empty file", "expect": {"error": "EMPTY_FILE"}},
                  {"id": "negative/text", "file": "text.pdf", "category": "wrong type", "expect": {"error": "UNSUPPORTED_FILE_TYPE"}}
                ]}""");
        Files.writeString(testSet.resolve("private/manifest.json"), """
                {"entries": [{"id": "photo-1", "file": "photo-1.jpg", "category": "phone photo",
                              "expect": {"values": {"fullName": "ΔΕΙΓΜΑΤΟΣ ΑΝΝΑ", "supplyNumber": "1-01234567-08"}}}]}""");
        for (String name : List.of("blur.png", "corner.png", "dark.png")) {
            Files.writeString(testSet.resolve(name), "image " + name);
        }
        Files.write(testSet.resolve("empty.pdf"), new byte[0]);
        Files.writeString(testSet.resolve("text.pdf"), "text, not a PDF");
        Files.writeString(testSet.resolve("private/photo-1.jpg"), "image photo");
    }

    private TestSetManifest manifest() throws IOException {
        return TestSetManifest.load(testSet, reference, JSON);
    }

    /** Reads every image as bill_a, with the name as given; a text file is refused as a real upload would be. */
    private TestSetMeasurement measurement(String name, Confidence nameConfidence) {
        TestSetMeasurement.Reading reading = upload -> {
            String content = new String(upload, StandardCharsets.UTF_8);
            if (content.startsWith("text")) {
                throw new UnsupportedDocumentException();
            }
            read.add(content);
            return reading(name, nameConfidence);
        };
        return new TestSetMeasurement(reading, JSON, folder.resolve("results/test-set"), testSet.resolve("private/results"),
                new PrintStream(console, true, StandardCharsets.UTF_8));
    }

    private static BillReading reading(String name, Confidence nameConfidence) {
        ExtractedBill bill = new ExtractedBill(name.isEmpty() ? ExtractedField.notFound() : ExtractedField.of(name, nameConfidence),
                ExtractedField.of("ΔΟΚΙΜΗΣ 22", Confidence.HIGH), ExtractedField.of("135 61", Confidence.HIGH),
                ExtractedField.of("ΑΓ.ΑΝΑΡΓΥΡΟΙ", Confidence.HIGH), ExtractedField.of("1 98765432 09", Confidence.HIGH));
        TokenUsage tokens = new TokenUsage(3000, 100);
        CostBreakdown cost = new CostBreakdown(tokens, new BigDecimal("0.10"), new BigDecimal("0.40"), new BigDecimal("0.8"),
                LocalDate.of(2026, 12, 11), URI.create("https://example.com/pricing"));
        ExtractionResult result = ExtractionResult.unmetered(bill, "test-model", tokens).withMetrics(new UsageMetrics(Duration.ofMillis(900), cost));
        return new BillReading(List.of(result), bill, List.of());
    }

    @Test
    void theManifestTakesValuesFromTheSamplesAndAddsThePrivateBills() throws IOException {
        TestSetManifest manifest = manifest();

        assertThat(manifest.entries()).extracting(TestSetManifest.Entry::id)
                .containsExactly("a/blur", "a/corner", "a/dark", "negative/empty", "negative/text", "private/photo-1");
        TestSetManifest.Entry corner = manifest.entries().get(1);
        assertThat(corner.expect().values()).containsEntry(FormField.SUPPLY_NUMBER, "1-98765432-09");
        assertThat(corner.expect().absent()).containsExactly(FormField.FULL_NAME);
        assertThat(manifest.entries().get(3).expect().needsModel()).isFalse();
        assertThat(manifest.entries().get(5).isPrivate()).isTrue();
        assertThat(manifest.entries().get(5).file()).isEqualTo(testSet.resolve("private/photo-1.jpg"));
    }

    @Test
    void aCutOffNameReadWithHighConfidenceAndNotHighlightedIsConfidentlyWrong() throws IOException {
        TestSetMeasurement measurement = measurement("ΥΠΟΘΕΤΙΚ", Confidence.HIGH);
        measurement.run(manifest(), new TestSetMeasurement.Options(List.of("a/corner"), 10, false), SETUP, Optional.empty());

        TestSetReport.FileResult judged = TestSetReport.judge(manifest().entries().get(1), measurement.currentResults(manifest()).get("a/corner"));

        assertThat(judged.fields()).filteredOn(TestSetReport.FieldResult::confidentlyWrong)
                .extracting(TestSetReport.FieldResult::field).containsExactly(FormField.FULL_NAME);
        assertThat(judged.fields()).filteredOn(field -> field.verdict() == TestSetReport.Verdict.CORRECT).hasSize(4);
    }

    @Test
    void anExpectedEmptyFieldLeftEmptyIsCorrectAndNumbersCompareByTheirDigits() throws IOException {
        TestSetMeasurement measurement = measurement("", Confidence.LOW);
        measurement.run(manifest(), new TestSetMeasurement.Options(List.of("a/"), 10, false), SETUP, Optional.empty());
        Map<String, JsonNode> results = measurement.currentResults(manifest());

        TestSetReport.FileResult corner = TestSetReport.judge(manifest().entries().get(1), results.get("a/corner"));
        TestSetReport.FileResult blur = TestSetReport.judge(manifest().entries().get(0), results.get("a/blur"));

        assertThat(corner.fields()).allMatch(field -> field.verdict() == TestSetReport.Verdict.CORRECT);
        assertThat(blur.fields()).filteredOn(field -> field.verdict() == TestSetReport.Verdict.MISSING)
                .extracting(TestSetReport.FieldResult::field).containsExactly(FormField.FULL_NAME);
    }

    @Test
    void spacingIsIgnoredEntirely() {
        assertThat(TestSetReport.same(FormField.CITY_AREA, "ΑΓ. ΑΝΑΡΓΥΡΟΙ", "ΑΓ.ΑΝΑΡΓΥΡΟΙ")).isTrue();
        assertThat(TestSetReport.same(FormField.CITY_AREA, "ΑΓ. ΑΝΑΡΓΥΡΩΝ", "ΑΓ.ΑΝΑΡΓΥΡΟΙ")).isFalse();
    }

    @Test
    void refusedFilesGetTheSameStatusAndCodeAsAnUploadAndNeedNoModel() throws IOException {
        TestSetMeasurement measurement = measurement("ΥΠΟΘΕΤΙΚΗ ΜΑΡΙΑ", Confidence.HIGH);

        measurement.run(manifest(), new TestSetMeasurement.Options(List.of("negative/"), 0, false), SETUP, Optional.of("GEMINI_API_KEY"));
        Map<String, JsonNode> results = measurement.currentResults(manifest());

        assertThat(results.get("negative/empty").path("status").asInt()).isEqualTo(400);
        assertThat(results.get("negative/empty").path("code").asText()).isEqualTo("EMPTY_FILE");
        assertThat(results.get("negative/text").path("status").asInt()).isEqualTo(415);
        assertThat(TestSetReport.judge(manifest().entries().get(4), results.get("negative/text")).errorHandledCleanly()).contains(true);
        assertThat(read).isEmpty();
    }

    @Test
    void theLimitCountsModelFilesAndAMeasuredFileIsSkippedUnlessForced() throws IOException {
        TestSetMeasurement measurement = measurement("ΥΠΟΘΕΤΙΚΗ ΜΑΡΙΑ", Confidence.HIGH);
        TestSetManifest manifest = manifest();

        measurement.run(manifest, new TestSetMeasurement.Options(List.of("a/", "negative/"), 2, false), SETUP, Optional.empty());
        assertThat(read).hasSize(2);
        assertThat(measurement.currentResults(manifest)).containsKeys("negative/empty", "negative/text");

        measurement.run(manifest, new TestSetMeasurement.Options(List.of("a/", "negative/"), 2, false), SETUP, Optional.empty());
        assertThat(read).hasSize(3);
        measurement.run(manifest, new TestSetMeasurement.Options(List.of("a/"), 2, false), SETUP, Optional.empty());
        assertThat(read).hasSize(3);

        measurement.run(manifest, new TestSetMeasurement.Options(List.of("a/"), 1, true), SETUP, Optional.empty());
        assertThat(read).hasSize(4);
    }

    @Test
    void aUsedUpQuotaStopsTheRunAndStoresNothingForThatFile() throws IOException {
        AtomicInteger calls = new AtomicInteger();
        TestSetMeasurement measurement = new TestSetMeasurement(upload -> {
            if (calls.incrementAndGet() == 2) {
                throw new ExtractionException(ExtractionFailure.QUOTA_USED_UP, "quota", false, null);
            }
            return reading("ΥΠΟΘΕΤΙΚΗ ΜΑΡΙΑ", Confidence.HIGH);
        }, JSON, folder.resolve("results/test-set"), testSet.resolve("private/results"), new PrintStream(console, true, StandardCharsets.UTF_8));

        Optional<String> stopped = measurement.run(manifest(), new TestSetMeasurement.Options(List.of("a/"), 10, false), SETUP, Optional.empty());

        assertThat(stopped).hasValueSatisfying(message -> assertThat(message).contains("a/corner").contains("run again later"));
        assertThat(measurement.currentResults(manifest())).containsOnlyKeys("a/blur");
    }

    @Test
    void aSecondReadingLostToTheServiceStopsTheRunAndStoresNothingForThatFile() throws IOException {
        Optional<String> stopped = withFailedSecondReading("QUOTA_USED_UP")
                .run(manifest(), new TestSetMeasurement.Options(List.of("a/"), 10, false), SETUP, Optional.empty());

        assertThat(stopped).hasValueSatisfying(message ->
                assertThat(message).contains("a/blur", "second reading", "QUOTA_USED_UP"));
        assertThat(measurement("", Confidence.LOW).currentResults(manifest())).isEmpty();
    }

    @Test
    void anUnusableSecondReadingIsAResultAndTheReportSaysSo() throws IOException {
        TestSetMeasurement measurement = withFailedSecondReading("ANSWER_UNUSABLE");

        Optional<String> stopped = measurement.run(manifest(), new TestSetMeasurement.Options(List.of("a/blur"), 10, false), SETUP, Optional.empty());

        assertThat(stopped).isEmpty();
        assertThat(measurement.currentResults(manifest()).get("a/blur").path("total").path("modelCalls").asInt()).isEqualTo(2);
        assertThat(TestSetReport.render(manifest(), measurement.currentResults(manifest()), "2026-12-24T12:00:00Z"))
                .contains("read, 2 call(s), second reading failed (ANSWER_UNUSABLE)");
    }

    private TestSetMeasurement withFailedSecondReading(String code) {
        return new TestSetMeasurement(upload -> {
            BillReading first = reading("ΥΠΟΘΕΤΙΚΗ ΜΑΡΙΑ", Confidence.LOW);
            return new BillReading(first.readings(), first.bill(), first.issues(), Optional.of(code));
        }, JSON, folder.resolve("results/test-set"), testSet.resolve("private/results"), new PrintStream(console, true, StandardCharsets.UTF_8));
    }

    @Test
    void aPrivateBillsResultStaysInThePrivateFolder() throws IOException {
        TestSetMeasurement measurement = measurement("ΔΕΙΓΜΑΤΟΣ ΑΝΝΑ", Confidence.HIGH);

        measurement.run(manifest(), new TestSetMeasurement.Options(List.of("private/"), 10, false), SETUP, Optional.empty());

        assertThat(testSet.resolve("private/results/private_photo-1.json")).exists();
        assertThat(folder.resolve("results/test-set")).doesNotExist();
    }

    @Test
    void aLogLineHoldingABillValueIsCounted() throws IOException {
        TestSetMeasurement measurement = new TestSetMeasurement(upload -> {
            log.info("Read supply 98765432");
            log.info("Read supply 19876543209 for the test");
            return reading("ΥΠΟΘΕΤΙΚΗ ΜΑΡΙΑ", Confidence.HIGH);
        }, JSON, folder.resolve("results/test-set"), testSet.resolve("private/results"), new PrintStream(console, true, StandardCharsets.UTF_8));

        measurement.run(manifest(), new TestSetMeasurement.Options(List.of("a/blur"), 10, false), SETUP, Optional.empty());

        assertThat(measurement.currentResults(manifest()).get("a/blur").path("logLinesWithBillValues").asInt()).isEqualTo(1);
    }

    @Test
    void theReportHasTheKeyNumbersAndNoValues() throws IOException {
        TestSetMeasurement measurement = measurement("ΥΠΟΘΕΤΙΚ", Confidence.HIGH);
        measurement.run(manifest(), new TestSetMeasurement.Options(List.of(), 10, false), SETUP, Optional.empty());

        String report = TestSetReport.render(manifest(), measurement.currentResults(manifest()), "2026-12-12T12:00:00Z");

        assertThat(report)
                .contains("| Confidently wrong | **5 field(s) in 4 file(s)** |")
                .contains("| Refused files answered with the expected code | 2 of 2 |")
                .contains("| corner-cut | 1 | 4 | 1 | 0 | 1 | 0 of 1 | 0 |")
                .doesNotContain("ΥΠΟΘΕΤΙΚ", "ΔΟΚΙΜΗΣ", "98765432", "ΔΕΙΓΜΑΤΟΣ");
        assertThat(console.toString(StandardCharsets.UTF_8)).doesNotContain("ΥΠΟΘΕΤΙΚ", "ΔΟΚΙΜΗΣ");
    }
}
