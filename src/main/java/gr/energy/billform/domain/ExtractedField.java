package gr.energy.billform.domain;

import java.util.Objects;
import java.util.Optional;

/**
 * One value read from the bill by the model, with the model's confidence. An empty value means the model
 * did not find it on the bill; blank text is treated as not found. A value that was not found always has
 * LOW confidence, so "missing" has a single representation.
 */
public record ExtractedField(Optional<String> value, Confidence confidence) {

    public ExtractedField {
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(confidence, "confidence");
        value = value.map(FieldText::normalize).filter(text -> !text.isEmpty());
        if (value.isEmpty()) {
            confidence = Confidence.LOW;
        }
    }

    /** Builds a field from a model response, where a missing value arrives as null. */
    public static ExtractedField of(String value, Confidence confidence) {
        return new ExtractedField(Optional.ofNullable(value), confidence);
    }

    public static ExtractedField notFound() {
        return new ExtractedField(Optional.empty(), Confidence.LOW);
    }

    /** The same value with its confidence lowered to {@code ceiling} if it was higher; never raised. */
    public ExtractedField withConfidenceAtMost(Confidence ceiling) {
        Objects.requireNonNull(ceiling, "ceiling");
        return confidence.compareTo(ceiling) < 0 ? new ExtractedField(value, ceiling) : this;
    }
}
