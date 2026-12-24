package gr.energy.billform.measurement;

import com.fasterxml.jackson.databind.JsonNode;
import gr.energy.billform.domain.BillReading;
import gr.energy.billform.domain.CostBreakdown;
import gr.energy.billform.domain.ExtractedField;
import gr.energy.billform.domain.ExtractionResult;
import gr.energy.billform.domain.FormField;
import gr.energy.billform.domain.ValidationIssue;
import gr.energy.billform.validation.PostalCodeValidator;
import gr.energy.billform.validation.SupplyNumberValidator;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** One result file: what a reading of one bill found, how it compares with the reference, what it took and cost. */
final class ResultRecord {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final int COST_DECIMALS = 8;
    private static final String REFERENCE = "samples/reference-values.json: what is printed on the fictional bill; a run of spaces counts as one";

    private ResultRecord() {
    }

    /**
     * @param reference the confirmed values by field name, or empty for a bill without them
     * @param setup     how the bill was read, in words
     */
    static Map<String, Object> of(String bill, Map<String, String> setup, BillReading reading, long wallClockMs,
                                  Optional<JsonNode> reference) {
        Map<String, Object> record = new LinkedHashMap<>();
        record.put("bill", bill);
        record.put("readAt", Instant.now().toString());
        record.put("setup", setup);
        record.put("ok", true);

        Set<FormField> toCheck = reading.fieldsToCheck();
        Map<String, Object> fields = new LinkedHashMap<>();
        int correct = 0;
        for (FormField field : FormField.values()) {
            ExtractedField read = reading.bill().field(field);
            String value = read.value().orElse(null);
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("value", value);
            entry.put("confidence", read.confidence().name());
            entry.put("highlighted", toCheck.contains(field));
            if (value != null && field == FormField.POSTAL_CODE) {
                entry.put("canonicalForValidation", PostalCodeValidator.canonical(value).orElse(null));
            }
            if (value != null && field == FormField.SUPPLY_NUMBER) {
                entry.put("canonicalForValidation", SupplyNumberValidator.canonical(value).orElse(null));
            }
            if (reference.isPresent()) {
                boolean matches = value != null && sameIgnoringSpacing(value, reference.get().path(field.formName()).asText());
                entry.put("matchesReference", matches);
                correct += matches ? 1 : 0;
            }
            fields.put(field.formName(), entry);
        }
        record.put("fields", fields);
        record.put("mailingAddress", reading.bill().mailingAddress().map(address -> {
            Map<String, Object> mailing = new LinkedHashMap<>();
            mailing.put("streetAddress", address.streetAddress().orElse(null));
            mailing.put("postalCode", address.postalCode().orElse(null));
            mailing.put("cityArea", address.cityArea().orElse(null));
            return mailing;
        }).orElse(null));
        List<Map<String, String>> issues = new ArrayList<>();
        for (ValidationIssue issue : reading.issues()) {
            issues.add(Map.of("field", issue.field().formName(), "message", issue.message()));
        }
        record.put("issues", issues);
        if (reference.isPresent()) {
            Map<String, Object> accuracy = new LinkedHashMap<>();
            accuracy.put("correct", correct);
            accuracy.put("of", FormField.values().length);
            accuracy.put("reference", REFERENCE);
            record.put("accuracy", accuracy);
        }

        List<Map<String, Object>> readings = new ArrayList<>();
        BigDecimal totalUsd = BigDecimal.ZERO;
        BigDecimal totalEur = BigDecimal.ZERO;
        int calls = 0;
        for (ExtractionResult result : reading.readings()) {
            // Every result here was metered: the factory wraps each model in the meter.
            CostBreakdown cost = result.metrics().orElseThrow().cost();
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("role", readings.isEmpty() ? "first reading" : "second reading");
            entry.put("modelVersion", result.model());
            entry.put("attempts", result.attempts());
            entry.put("retries", result.attempts() - 1);
            entry.put("responseTimeMs", result.metrics().orElseThrow().latency().toMillis());
            entry.put("tokens", Map.of("input", result.tokenUsage().inputTokens(), "output", result.tokenUsage().outputTokens()));
            entry.put("cost", costSteps(cost));
            readings.add(entry);
            totalUsd = totalUsd.add(cost.totalCostUsd());
            totalEur = totalEur.add(cost.totalCostEur());
            calls += result.attempts();
        }
        record.put("readings", readings);
        Map<String, Object> total = new LinkedHashMap<>();
        // A failed second reading was a call too, though its tokens and cost are not known.
        total.put("modelCalls", calls + (reading.secondReadingFailure().isPresent() ? 1 : 0));
        total.put("secondReading", reading.readings().size() > 1);
        reading.secondReadingFailure().ifPresent(code -> total.put("secondReadingFailure", code));
        total.put("costUsd", rounded(totalUsd));
        total.put("costEur", rounded(totalEur));
        total.put("wallClockMsIncludingRetriesAndWaits", wallClockMs);
        record.put("total", total);
        return record;
    }

    /** The cost worked out step by step, so a reader can check it: tokens × price → USD → EUR. */
    private static Map<String, Object> costSteps(CostBreakdown cost) {
        Map<String, Object> steps = new LinkedHashMap<>();
        steps.put("inputUsdPerMillionTokens", cost.inputUsdPerMillionTokens());
        steps.put("outputUsdPerMillionTokens", cost.outputUsdPerMillionTokens());
        steps.put("inputCostUsd", cost.inputCostUsd());
        steps.put("outputCostUsd", cost.outputCostUsd());
        steps.put("totalCostUsd", cost.totalCostUsd());
        steps.put("usdToEur", cost.usdToEurRate());
        steps.put("totalCostEur", rounded(cost.totalCostEur()));
        steps.put("priceList", cost.priceListSource().toString());
        steps.put("priceListReadOn", cost.priceListDate().toString());
        return steps;
    }

    private static BigDecimal rounded(BigDecimal amount) {
        return amount.setScale(COST_DECIMALS, RoundingMode.HALF_UP);
    }

    private static boolean sameIgnoringSpacing(String a, String b) {
        return WHITESPACE.matcher(a.strip()).replaceAll(" ").equals(WHITESPACE.matcher(b.strip()).replaceAll(" "));
    }
}
