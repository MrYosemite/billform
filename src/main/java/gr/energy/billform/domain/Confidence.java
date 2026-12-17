package gr.energy.billform.domain;

/**
 * How sure the model is about one extracted value. LOW values are highlighted for the user to check.
 * Declared from most to least sure, so a lower level compares greater.
 */
public enum Confidence {
    HIGH,
    MEDIUM,
    LOW
}
