package gr.energy.billform.application;

import gr.energy.billform.application.ExtractionFailure;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import gr.energy.billform.domain.Confidence;
import gr.energy.billform.domain.CostBreakdown;
import gr.energy.billform.domain.ExtractedBill;
import gr.energy.billform.domain.ExtractedField;
import gr.energy.billform.domain.ExtractionResult;
import gr.energy.billform.domain.ImageFormat;
import gr.energy.billform.domain.PageImage;
import gr.energy.billform.domain.TokenUsage;
import gr.energy.billform.domain.UsageMetrics;
import gr.energy.billform.validation.FormValidator;
import gr.energy.billform.validation.SupplyAddressCrossCheck;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.function.LongSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

/** The one line of totals each bill ends with. */
class BillReaderLogTest {

    private static final List<PageImage> PAGE = List.of(new PageImage(1, ImageFormat.JPEG, new byte[] {1}, 1, 1));
    private static final long FOUR_AND_A_FIFTH_SECONDS = 4_200_000_000L;
    private static final String NAME = "ΔΗΜΗΤΡΙΟΥ ΕΛΕΝΗ";

    private final Logger logger = (Logger) LoggerFactory.getLogger(BillReader.class);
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
    void aBillEndsWithOneLineOfItsTotals() {
        // The first model needed a retry; the second read the doubtful city.
        BillExtractor first = pages -> metered(bill(Confidence.LOW), new TokenUsage(2_000, 500), "0.30", "2.50").withAttempts(2);
        BillExtractor second = pages -> metered(bill(Confidence.HIGH), new TokenUsage(1_000, 100), "0.75", "3.75");

        reader(first, second).read(PAGE);

        // 0.00185 + 0.001125 USD, at 0.8 euro to the dollar.
        assertThat(totals()).isEqualTo("Bill read: latencyMs=4200 calls=3 secondReading=used inputTokens=3000"
                + " outputTokens=600 costUsd=0.00297500 costEur=0.00238000 issues=0");
    }

    @Test
    void aFailedSecondReadingCountsAsACallWithoutCost() {
        BillExtractor first = pages -> metered(bill(Confidence.LOW), new TokenUsage(2_000, 500), "0.30", "2.50");
        BillExtractor second = pages -> {
            throw new ExtractionException(ExtractionFailure.UNAVAILABLE, "The model service returned an error (HTTP 503).", true, null);
        };

        reader(first, second).read(PAGE);

        assertThat(totals()).isEqualTo("Bill read: latencyMs=4200 calls=2 secondReading=failed inputTokens=2000"
                + " outputTokens=500 costUsd=0.00185000 costEur=0.00148000 issues=0");
    }

    @Test
    void aBillThatCannotBeReadEndsWithTheError() {
        BillExtractor first = pages -> {
            throw new ExtractionException(ExtractionFailure.UNAVAILABLE, "The model service could not be reached.", true, null);
        };

        assertThatThrownBy(() -> reader(first, first).read(PAGE)).isInstanceOf(ExtractionException.class);

        assertThat(logged.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage())
                    .isEqualTo("Bill not read: latencyMs=4200 error=\"The model service could not be reached.\"");
        });
    }

    @Test
    void anUnexpectedErrorIsLoggedByItsTypeOnly() {
        BillExtractor first = pages -> {
            throw new IllegalStateException("could not parse " + NAME);
        };

        assertThatThrownBy(() -> reader(first, first).read(PAGE)).isInstanceOf(IllegalStateException.class);

        assertThat(logged.list).singleElement().satisfies(event -> assertThat(event.getFormattedMessage())
                .isEqualTo("Bill not read: latencyMs=4200 error=java.lang.IllegalStateException"));
    }

    @Test
    void nothingReadFromTheBillIsLogged() {
        BillExtractor first = pages -> metered(bill(Confidence.LOW), new TokenUsage(2_000, 500), "0.30", "2.50");
        BillExtractor second = pages -> metered(bill(Confidence.HIGH), new TokenUsage(1_000, 100), "0.75", "3.75");

        reader(first, second).read(PAGE);

        assertThat(logged.list).extracting(ILoggingEvent::getFormattedMessage)
                .noneMatch(line -> line.contains(NAME) || line.contains("ΑΙΟΛΟΥ") || line.contains("105 51")
                        || line.contains("ΑΘΗΝΑ") || line.contains("23456789"));
    }

    private String totals() {
        return logged.list.stream().map(ILoggingEvent::getFormattedMessage)
                .filter(line -> line.startsWith("Bill read:"))
                .reduce((only, another) -> {
                    throw new AssertionError("More than one line of totals");
                })
                .orElseThrow();
    }

    /** A clock that moves on by 4.2 s each time it is read: once at the start of a bill, once at the end. */
    private static BillReader reader(BillExtractor first, BillExtractor second) {
        long[] now = {0};
        LongSupplier clock = () -> {
            long reading = now[0];
            now[0] += FOUR_AND_A_FIFTH_SECONDS;
            return reading;
        };
        return new BillReader(first, Optional.of(second), FormValidator.standard(), new SupplyAddressCrossCheck(), clock);
    }

    /** Priced at 1.25 dollars for a euro, so a dollar is exactly 0.8 euro. */
    private static ExtractionResult metered(ExtractedBill bill, TokenUsage tokens, String inputPrice, String outputPrice) {
        CostBreakdown cost = new CostBreakdown(tokens, new BigDecimal(inputPrice), new BigDecimal(outputPrice),
                new BigDecimal("0.8"), LocalDate.of(2026, 12, 11), URI.create("https://example.com/pricing"));
        return ExtractionResult.unmetered(bill, "test-model", tokens).withMetrics(new UsageMetrics(Duration.ofMillis(900), cost));
    }

    private static ExtractedBill bill(Confidence cityConfidence) {
        return new ExtractedBill(
                ExtractedField.of(NAME, Confidence.HIGH),
                ExtractedField.of("ΑΙΟΛΟΥ 8", Confidence.HIGH),
                ExtractedField.of("105 51", Confidence.HIGH),
                ExtractedField.of("ΑΘΗΝΑ", cityConfidence),
                ExtractedField.of("1 23456789-01 2", Confidence.HIGH));
    }
}
