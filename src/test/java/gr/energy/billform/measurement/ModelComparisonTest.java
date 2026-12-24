package gr.energy.billform.measurement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import gr.energy.billform.application.DocumentPreprocessor;
import gr.energy.billform.application.ExtractBillUseCase;
import gr.energy.billform.application.ExtractionException;
import gr.energy.billform.application.ExtractionFailure;
import gr.energy.billform.config.ModelProperties;
import gr.energy.billform.domain.BillReading;
import gr.energy.billform.domain.Confidence;
import gr.energy.billform.domain.CostBreakdown;
import gr.energy.billform.domain.ExtractedBill;
import gr.energy.billform.domain.ExtractedField;
import gr.energy.billform.domain.ExtractionResult;
import gr.energy.billform.domain.TokenUsage;
import gr.energy.billform.domain.UsageMetrics;
import gr.energy.billform.extraction.BillExtractorFactory;
import gr.energy.billform.extraction.ModelProvider;
import gr.energy.billform.validation.FormValidator;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.mock.env.MockEnvironment;

class ModelComparisonTest {

    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();
    private static final String REFERENCE = """
            {"bill_a": {"fullName": "ΥΠΟΘΕΤΙΚΗ ΜΑΡΙΑ", "streetAddress": "ΔΟΚΙΜΗΣ 22", "postalCode": "135 61",
                        "cityArea": "ΑΘΗΝΑ", "supplyNumber": "1 98765432-09"}}""";

    @TempDir
    Path folder;

    private final List<String> read = new ArrayList<>();
    private List<Path> bills;
    private JsonNode reference;

    @BeforeEach
    void oneBill() throws IOException {
        Path samples = Files.createDirectories(folder.resolve("samples"));
        bills = List.of(Files.writeString(samples.resolve("bill_a.pdf"), "a bill"));
        Files.writeString(samples.resolve("reference-values.json"), REFERENCE);
        reference = JSON.readTree(REFERENCE);
    }

    /** Setting B reads the city wrong; the others read everything right. */
    private static BillReading reading(ModelComparison.Setting setting) {
        String city = setting.name().startsWith("B") ? "ΑΘΗΝΩΝ" : "ΑΘΗΝΑ";
        ExtractedBill bill = new ExtractedBill(ExtractedField.of("ΥΠΟΘΕΤΙΚΗ ΜΑΡΙΑ", Confidence.HIGH),
                ExtractedField.of("ΔΟΚΙΜΗΣ 22", Confidence.HIGH), ExtractedField.of("135 61", Confidence.HIGH),
                ExtractedField.of(city, Confidence.HIGH), ExtractedField.of("1 98765432-09", Confidence.HIGH));
        TokenUsage tokens = new TokenUsage(3000, 100);
        CostBreakdown cost = new CostBreakdown(tokens, new BigDecimal("0.10"), new BigDecimal("0.40"), new BigDecimal("0.8"),
                LocalDate.of(2026, 12, 11), URI.create("https://example.com/pricing"));
        return new BillReading(List.of(ExtractionResult.unmetered(bill, setting.model(), tokens)
                .withMetrics(new UsageMetrics(Duration.ofMillis(1250), cost))), bill, List.of());
    }

    private ModelComparison comparison(String failingSetting, ExtractionFailure failure) {
        return new ModelComparison(JSON, folder.resolve("results/comparison"), setting -> new ModelComparison.Reader(upload -> {
            read.add(setting.name().substring(0, 1));
            if (setting.name().startsWith(failingSetting)) {
                throw new ExtractionException(failure, "The service said no.", false, null);
            }
            return reading(setting);
        }, Map.of("reading", setting.model())), new PrintStream(OutputStream.nullOutputStream()));
    }

    private ModelComparison working() {
        return comparison("none", ExtractionFailure.UNAVAILABLE);
    }

    @Test
    void eachSettingGetsAFilePerBillAndTheSummaryShowsWrongFields() throws IOException {
        ModelComparison comparison = working();

        assertThat(comparison.run(bills, reference, false)).isEmpty();

        JsonNode stored = JSON.readTree(folder.resolve("results/comparison/B_flash-3.8_low/bill_a.json").toFile());
        assertThat(stored.path("accuracy").path("correct").asInt()).isEqualTo(4);
        assertThat(stored.path("readings").path(0).path("tokens").path("input").asInt()).isEqualTo(3000);
        // 3000 x 0.10 + 100 x 0.40 USD per million = 0.00034 USD, x 0.8 = 0.000272 EUR
        assertThat(comparison.render(bills))
                .contains("Measured 3 of 3 readings")
                .contains("| A_flash-3.8_medium | gemini-3.8-flash, medium | 1 of 1 | 5 of 5 | 1.3 s | 0 | EUR 0.000272 |")
                .contains("| B_flash-3.8_low | gemini-3.8-flash, low | 1 of 1 | 4 of 5 | 1.3 s | 0 | EUR 0.000272 |")
                .contains("(comparison/B_flash-3.8_low/bill_a.json) | 4 of 5 | cityArea | 1.3 s |")
                .doesNotContain("Not measured yet");
    }

    @Test
    void aSettingTheServiceStopsIsLeftForTheNextRunAndTheOthersGoOn() throws IOException {
        List<String> stopped = comparison("A", ExtractionFailure.QUOTA_USED_UP).run(bills, reference, false);

        assertThat(stopped).singleElement().satisfies(message -> assertThat(message).contains("A_flash-3.8_medium/bill_a", "QUOTA_USED_UP"));
        assertThat(working().render(bills)).contains("Measured 2 of 3 readings", "Not measured yet (1)", "| 0 of 1 |");

        read.clear();
        assertThat(working().run(bills, reference, false)).isEmpty();
        assertThat(read).containsExactly("A");
        working().run(bills, reference, true);
        assertThat(read).containsExactly("A", "A", "B", "C");
    }

    @Test
    void anUnusableAnswerIsStoredAndShownAsAFailure() throws IOException {
        ModelComparison comparison = comparison("C", ExtractionFailure.ANSWER_UNUSABLE);

        assertThat(comparison.run(bills, reference, false)).isEmpty();

        assertThat(comparison.render(bills)).contains("Measured 3 of 3 readings", "no usable answer (ANSWER_UNUSABLE)");
    }

    @Test
    void theRunnerGivesEachModelTheAppsOwnTimeoutAndKeepsARecordOfAStop() throws IOException {
        Path results = Files.createDirectories(folder.resolve("results"));
        BillExtractorFactory extractors = mock(BillExtractorFactory.class);
        when(extractors.create(any(), any(), any(), any())).thenReturn(pages -> {
            throw new ExtractionException(ExtractionFailure.UNAVAILABLE, "The service is busy.", false, null);
        });
        ModelProperties model = new ModelProperties(ModelProvider.GEMINI, "gemini-3.5-flash-lite", ModelProperties.Effort.MINIMAL,
                new ModelProperties.SecondReading(ModelProvider.GEMINI, "gemini-3.8-flash", ModelProperties.Effort.LOW, Duration.ofSeconds(60)),
                4096, Duration.ofSeconds(20), Duration.ZERO);
        MeasurementRunner runner = new MeasurementRunner(mock(ExtractBillUseCase.class), mock(DocumentPreprocessor.class), extractors,
                FormValidator.standard(), model, new MockEnvironment().withProperty("GEMINI_API_KEY", "dummy"), JSON,
                folder.resolve("samples"), results, folder.resolve("samples/reference-values.json"), folder.resolve("test-set"));

        runner.run(new DefaultApplicationArguments("--compare"));

        verify(extractors).create(ModelProvider.GEMINI, "gemini-3.8-flash", "medium", Duration.ofSeconds(60));
        verify(extractors).create(ModelProvider.GEMINI, "gemini-3.8-flash", "low", Duration.ofSeconds(60));
        verify(extractors).create(ModelProvider.GEMINI, "gemini-3.5-flash-lite", "minimal", Duration.ofSeconds(20));
        assertThat(runner.getExitCode()).isEqualTo(1);
        assertThat(Files.readAllLines(results.resolve("stopped-runs.txt"))).hasSize(3).allMatch(line -> line.contains("UNAVAILABLE"));
        assertThat(results.resolve("model_comparison.md")).content().contains("Measured 0 of 3 readings");
    }
}
