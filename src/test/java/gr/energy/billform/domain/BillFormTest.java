package gr.energy.billform.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class BillFormTest {

    @Test
    void nullBecomesEmptyAndWhitespaceIsNormalised() {
        BillForm form = new BillForm(null, " Ερμού\n12 ", "105  63", null, "");

        assertThat(form.fullName()).isEmpty();
        assertThat(form.streetAddress()).isEqualTo("Ερμού 12");
        assertThat(form.postalCode()).isEqualTo("105 63");
        assertThat(form.cityArea()).isEmpty();
    }

    @Test
    void formsThatDifferOnlyInSpacingAreEqual() {
        assertThat(new BillForm("Α  Β", "Οδός\n1", "", "", ""))
                .isEqualTo(new BillForm("Α Β", "Οδός 1", "", "", ""));
    }

    @Test
    void valueLooksUpEachField() {
        BillForm form = new BillForm("name", "street", "postal", "city", "supply");

        assertThat(form.value(FormField.FULL_NAME)).isEqualTo("name");
        assertThat(form.value(FormField.STREET_ADDRESS)).isEqualTo("street");
        assertThat(form.value(FormField.POSTAL_CODE)).isEqualTo("postal");
        assertThat(form.value(FormField.CITY_AREA)).isEqualTo("city");
        assertThat(form.value(FormField.SUPPLY_NUMBER)).isEqualTo("supply");
    }

    /** Soft hyphen, byte-order mark, left-to-right mark: copied along, never seen. */
    @ParameterizedTest
    @ValueSource(strings = {"\u00ad", "\ufeff", "\u200e"})
    void invisibleCharactersAreRemoved(String invisible) {
        BillForm form = new BillForm(invisible, "ΕΡΜΟΥ" + invisible + " 12", "105" + invisible + "63", "", "1 2345" + invisible + "6789-01");

        assertThat(form.fullName()).isEmpty();
        assertThat(form.streetAddress()).isEqualTo("ΕΡΜΟΥ 12");
        assertThat(form.postalCode()).isEqualTo("10563");
        assertThat(form.supplyNumber()).isEqualTo("1 23456789-01");
    }

    /** A zero-width space marks a break between words, so it keeps them apart. */
    @Test
    void aZeroWidthSpaceBecomesASpace() {
        BillForm form = new BillForm("\u200b", "ΕΡΜΟΥ\u200b12", "105\u200b 63", "", "");

        assertThat(form.fullName()).isEmpty();
        assertThat(form.streetAddress()).isEqualTo("ΕΡΜΟΥ 12");
        assertThat(form.postalCode()).isEqualTo("105 63");
    }

    @Test
    void aFoundValueOfOnlyInvisibleCharactersCountsAsNotFound() {
        assertThat(ExtractedField.of("\u200b\ufeff", Confidence.HIGH)).isEqualTo(ExtractedField.notFound());
    }
}
