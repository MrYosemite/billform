package gr.energy.billform.extraction;

import gr.energy.billform.application.ExtractionFailure;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import gr.energy.billform.application.BillExtractor;
import gr.energy.billform.application.ExtractionException;
import gr.energy.billform.domain.Confidence;
import gr.energy.billform.domain.ExtractedBill;
import gr.energy.billform.domain.ExtractedField;
import gr.energy.billform.domain.ExtractionResult;
import gr.energy.billform.domain.ImageFormat;
import gr.energy.billform.domain.PageImage;
import gr.energy.billform.domain.TokenUsage;
import gr.energy.billform.domain.UsageMetrics;
import gr.energy.billform.pricing.ModelPrice;
import gr.energy.billform.pricing.PriceList;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class MeteredBillExtractorTest {

    private static final List<PageImage> PAGE = List.of(new PageImage(1, ImageFormat.JPEG, new byte[] {1}, 1, 1));
    private static final ExtractedBill BILL = new ExtractedBill(
            ExtractedField.of("ΠΑΠΑΔΟΠΟΥΛΟΥ ΜΑΡΙΑ", Confidence.HIGH),
            ExtractedField.of("ΑΙΟΛΟΥ 8", Confidence.HIGH),
            ExtractedField.of("105 51", Confidence.HIGH),
            ExtractedField.of("ΑΘΗΝΑ", Confidence.HIGH),
            ExtractedField.of("1 23456789-01 2", Confidence.HIGH));
    /** 1.25 dollars for a euro, so a dollar is exactly 0.8 euro. */
    private static final PriceList PRICES = new PriceList(
            Map.of("test-model", new ModelPrice(new BigDecimal("0.30"), new BigDecimal("2.50"),
                    URI.create("https://example.com/pricing"), LocalDate.of(2026, 12, 11))),
            new BigDecimal("1.25"));
    private static final long ONE_AND_A_HALF_SECONDS = 1_500_000_000L;

    private final Logger logger = (Logger) LoggerFactory.getLogger(MeteredBillExtractor.class);
    private final ListAppender<ILoggingEvent> logged = new ListAppender<>();

    @BeforeEach
    void captureTheLog() {
        logged.start();
        logger.addAppender(logged);
    }

    @AfterEach
    void releaseTheLog() {
        logger.detachAppender(logged);
    }

    @Test
    void aSuccessfulCallGetsItsLatencyAndStepByStepCost() {
        BillExtractor model = pages -> ExtractionResult.unmetered(BILL, "test-model-001", new TokenUsage(2_000, 500));

        ExtractionResult result = metered(model).extract(PAGE);

        UsageMetrics metrics = result.metrics().orElseThrow();
        assertThat(metrics.latency()).isEqualTo(Duration.ofMillis(1_500));
        assertThat(metrics.cost().inputCostUsd()).isEqualByComparingTo("0.0006");
        assertThat(metrics.cost().outputCostUsd()).isEqualByComparingTo("0.00125");
        assertThat(metrics.cost().totalCostEur()).isEqualByComparingTo("0.00148");
        assertThat(result.bill()).isEqualTo(BILL);
    }

    @Test
    void aSuccessfulCallIsLoggedOnOneLineWithoutTheBill() {
        BillExtractor model = pages -> ExtractionResult.unmetered(BILL, "test-model-001", new TokenUsage(2_000, 500));

        metered(model).extract(PAGE);

        assertThat(logged.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.INFO);
            assertThat(event.getFormattedMessage()).isEqualTo(
                    "Model call succeeded: model=test-model modelVersion=test-model-001 latencyMs=1500"
                            + " inputTokens=2000 outputTokens=500 costUsd=0.00185000 costEur=0.00148000");
        });
    }

    @Test
    void aFailedCallIsLoggedAndPassedOnUnchanged() {
        ExtractionException unavailable = new ExtractionException(ExtractionFailure.UNAVAILABLE, "The model service returned an error (HTTP 503).", true, null);
        BillExtractor model = pages -> {
            throw unavailable;
        };

        assertThatThrownBy(() -> metered(model).extract(PAGE)).isSameAs(unavailable);
        assertThat(logged.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).isEqualTo(
                    "Model call failed: model=test-model latencyMs=1500 retryable=true"
                            + " error=\"The model service returned an error (HTTP 503).\"");
        });
    }

    @Test
    void anUnexpectedFailureIsLoggedByItsTypeOnly() {
        IllegalStateException unexpected = new IllegalStateException("could not parse ΠΑΠΑΔΟΠΟΥΛΟΥ ΜΑΡΙΑ");
        BillExtractor model = pages -> {
            throw unexpected;
        };

        assertThatThrownBy(() -> metered(model).extract(PAGE)).isSameAs(unexpected);
        assertThat(logged.list).singleElement().satisfies(event -> assertThat(event.getFormattedMessage()).isEqualTo(
                "Model call failed: model=test-model latencyMs=1500 error=java.lang.IllegalStateException"));
        assertThat(logged.list.getFirst().getThrowableProxy()).isNull();
    }

    @Test
    void aModelWithoutAPriceIsRejectedWhenTheMeterIsBuilt() {
        BillExtractor model = pages -> ExtractionResult.unmetered(BILL, "other-model", new TokenUsage(1, 1));

        assertThatIllegalArgumentException()
                .isThrownBy(() -> new MeteredBillExtractor(model, "other-model", PRICES))
                .withMessage("No price for model 'other-model': add it to app.pricing.models");
    }

    /** A clock that moves on by 1.5 s between the start and the end of each call. */
    private static MeteredBillExtractor metered(BillExtractor model) {
        long[] now = {0};
        LongSupplier clock = () -> {
            long reading = now[0];
            now[0] += ONE_AND_A_HALF_SECONDS;
            return reading;
        };
        return new MeteredBillExtractor(model, "test-model", PRICES, clock);
    }
}
