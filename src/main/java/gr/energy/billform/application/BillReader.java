package gr.energy.billform.application;

import gr.energy.billform.domain.BillReading;
import gr.energy.billform.domain.CostBreakdown;
import gr.energy.billform.domain.ExtractedBill;
import gr.energy.billform.domain.ExtractionResult;
import gr.energy.billform.domain.FormField;
import gr.energy.billform.domain.PageImage;
import gr.energy.billform.domain.UsageMetrics;
import gr.energy.billform.domain.ValidationIssue;
import gr.energy.billform.validation.FormValidator;
import gr.energy.billform.validation.SupplyAddressCrossCheck;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads one uploaded bill for the form. A fast, cheap model reads every bill. A stronger model reads it
 * again only when the first reading leaves a field doubtful: LOW confidence (a missing field always is)
 * or a value that fails validation. The second reading replaces only those doubtful fields, and only
 * where it is sure of its own value or the first reading found nothing; fields the first reading read
 * clearly are kept, so a second reading can add to the form but never cost it a good value.
 *
 * <p>The second reading is made once and never retried; if it fails, for whatever reason, the first
 * reading stands, and the doubtful fields are highlighted anyway. With the first reader's one retry, a
 * bill costs at most three model calls.
 *
 * <p>Last, the supply address is cross-checked with the mailing address and the form is validated, so the
 * user sees what to check.
 *
 * <p>Each bill ends with one log line of its totals: time, model calls, tokens, cost and the number of
 * issues, or the error if it could not be read. Each model call has its own line besides, from the meter.
 * Neither holds anything read from the bill.
 */
public final class BillReader {

    private static final Logger log = LoggerFactory.getLogger(BillReader.class);
    private static final int LOGGED_DECIMALS = 8;

    private final BillExtractor firstReader;
    private final Optional<BillExtractor> secondReader;
    private final FormValidator validator;
    private final SupplyAddressCrossCheck crossCheck;
    private final LongSupplier nanoTime;

    /**
     * @param firstReader  reads every bill; give it its retry
     * @param secondReader reads a bill again when the first reading needs it; empty to never read twice
     */
    public BillReader(
            BillExtractor firstReader,
            Optional<BillExtractor> secondReader,
            FormValidator validator,
            SupplyAddressCrossCheck crossCheck) {
        this(firstReader, secondReader, validator, crossCheck, System::nanoTime);
    }

    BillReader(
            BillExtractor firstReader,
            Optional<BillExtractor> secondReader,
            FormValidator validator,
            SupplyAddressCrossCheck crossCheck,
            LongSupplier nanoTime) {
        this.firstReader = Objects.requireNonNull(firstReader, "firstReader");
        this.secondReader = Objects.requireNonNull(secondReader, "secondReader");
        this.validator = Objects.requireNonNull(validator, "validator");
        this.crossCheck = Objects.requireNonNull(crossCheck, "crossCheck");
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime");
    }

    /**
     * @throws ExtractionException if the first reading fails; the user then fills in the form by hand
     */
    public BillReading read(List<PageImage> pages) {
        long start = nanoTime.getAsLong();
        ExtractionResult first;
        try {
            first = firstReader.extract(pages);
        } catch (ExtractionException e) {
            log.warn("Bill not read: latencyMs={} error=\"{}\"", millisSince(start), e.getMessage());
            throw e;
        } catch (RuntimeException e) {
            // Not one of ours, so its message may quote the bill: the type only.
            log.warn("Bill not read: latencyMs={} error={}", millisSince(start), e.getClass().getName());
            throw e;
        }
        List<ExtractionResult> readings = new ArrayList<>(List.of(first));
        ExtractedBill bill = first.bill();
        SecondReadingOutcome outcome = SecondReadingOutcome.NONE;
        Optional<String> secondReadingFailure = Optional.empty();
        Set<FormField> doubtful = doubtfulFields(bill);
        if (secondReader.isPresent() && !doubtful.isEmpty()) {
            // Field names only: the values are personal data.
            log.info("Reading the bill again with the second model, for {}", doubtful);
            SecondReading second = secondReading(secondReader.get(), pages);
            secondReadingFailure = second.failure();
            outcome = second.result().isPresent() ? SecondReadingOutcome.USED : SecondReadingOutcome.FAILED;
            if (second.result().isPresent()) {
                readings.add(second.result().get());
                bill = merge(bill, doubtful, second.result().get().bill());
            }
        }
        SupplyAddressCrossCheck.Outcome checked = crossCheck.check(bill);
        List<ValidationIssue> issues = new ArrayList<>(validator.validate(checked.bill().toForm()));
        checked.issue().ifPresent(issues::add);
        issues.sort(Comparator.comparing(ValidationIssue::field));
        BillReading reading = new BillReading(readings, checked.bill(), issues, secondReadingFailure);
        logTotals(reading, outcome, millisSince(start));
        return reading;
    }

    private enum SecondReadingOutcome { NONE, USED, FAILED }

    /** The second reading's result, or the code of why it failed. */
    private record SecondReading(Optional<ExtractionResult> result, Optional<String> failure) {

        static SecondReading failed(String code) {
            return new SecondReading(Optional.empty(), Optional.of(code));
        }
    }

    /** Failed calls count as calls but add no tokens or cost, which are not known for them. */
    private static void logTotals(BillReading reading, SecondReadingOutcome outcome, long latencyMs) {
        int calls = reading.readings().stream().mapToInt(ExtractionResult::attempts).sum()
                + (outcome == SecondReadingOutcome.FAILED ? 1 : 0);
        long inputTokens = reading.readings().stream().mapToLong(result -> result.tokenUsage().inputTokens()).sum();
        long outputTokens = reading.readings().stream().mapToLong(result -> result.tokenUsage().outputTokens()).sum();
        List<CostBreakdown> costs = reading.readings().stream()
                .flatMap(result -> result.metrics().stream())
                .map(UsageMetrics::cost)
                .toList();
        log.info("Bill read: latencyMs={} calls={} secondReading={} inputTokens={} outputTokens={} costUsd={} costEur={} issues={}",
                latencyMs, calls, outcome.name().toLowerCase(Locale.ROOT), inputTokens, outputTokens,
                sum(costs, CostBreakdown::totalCostUsd), sum(costs, CostBreakdown::totalCostEur), reading.issues().size());
    }

    private static String sum(List<CostBreakdown> costs, Function<CostBreakdown, BigDecimal> amount) {
        return costs.stream().map(amount).reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(LOGGED_DECIMALS, RoundingMode.HALF_UP).toPlainString();
    }

    private long millisSince(long start) {
        return Duration.ofNanos(nanoTime.getAsLong() - start).toMillis();
    }

    /** The fields the form would highlight: LOW confidence or a value that fails validation. */
    private Set<FormField> doubtfulFields(ExtractedBill bill) {
        return bill.fieldsToCheck(validator.validate(bill.toForm()));
    }

    /**
     * The first reading, with each doubtful field taken from the second reading where the second is sure
     * of it, or where the first found nothing and the second found something.
     */
    private ExtractedBill merge(ExtractedBill first, Set<FormField> doubtful, ExtractedBill second) {
        Set<FormField> doubtfulInSecond = doubtfulFields(second);
        ExtractedBill merged = first;
        for (FormField field : doubtful) {
            boolean secondIsSure = !doubtfulInSecond.contains(field);
            boolean onlySecondFoundIt = first.field(field).value().isEmpty() && second.field(field).value().isPresent();
            if (secondIsSure || onlySecondFoundIt) {
                merged = merged.with(field, second.field(field));
            }
        }
        // Only compared with the supply address: the stronger model's, if it saw one.
        return merged.withMailingAddress(second.mailingAddress().or(first::mailingAddress));
    }

    private static SecondReading secondReading(BillExtractor reader, List<PageImage> pages) {
        try {
            return new SecondReading(Optional.of(reader.extract(pages)), Optional.empty());
        } catch (ExtractionException e) {
            log.warn("The second reading failed, so the first one stands: {}", e.getMessage());
            return SecondReading.failed(e.failure().name());
        } catch (RuntimeException e) {
            // Not one of ours, so its message may quote the bill: the type only.
            log.warn("The second reading failed unexpectedly ({}), so the first one stands", e.getClass().getName());
            return SecondReading.failed("UNEXPECTED");
        }
    }
}
