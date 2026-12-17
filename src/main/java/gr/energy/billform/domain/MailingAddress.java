package gr.energy.billform.domain;

import java.util.Objects;
import java.util.Optional;

/**
 * The mailing address printed on the bill apart from the supply address, as the model copied it. It never
 * fills the form; it is only compared with the supply address. Blank parts count as missing.
 */
public record MailingAddress(Optional<String> streetAddress, Optional<String> postalCode, Optional<String> cityArea) {

    public MailingAddress {
        streetAddress = clean(Objects.requireNonNull(streetAddress, "streetAddress"));
        postalCode = clean(Objects.requireNonNull(postalCode, "postalCode"));
        cityArea = clean(Objects.requireNonNull(cityArea, "cityArea"));
    }

    /** Builds an address from a model response, where a missing part arrives as null. */
    public static MailingAddress of(String streetAddress, String postalCode, String cityArea) {
        return new MailingAddress(Optional.ofNullable(streetAddress), Optional.ofNullable(postalCode), Optional.ofNullable(cityArea));
    }

    public boolean isEmpty() {
        return streetAddress.isEmpty() && postalCode.isEmpty() && cityArea.isEmpty();
    }

    private static Optional<String> clean(Optional<String> part) {
        return part.map(FieldText::normalize).filter(text -> !text.isEmpty());
    }
}
