package gr.energy.billform.validation;

import gr.energy.billform.domain.Confidence;
import gr.energy.billform.domain.ExtractedBill;
import gr.energy.billform.domain.FormField;
import gr.energy.billform.domain.IssueCode;
import gr.energy.billform.domain.MailingAddress;
import gr.energy.billform.domain.ValidationIssue;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/**
 * Compares the supply address with the mailing address printed on the same bill. When both have the same
 * street and postal code but name a different city or area, they are almost surely the same building
 * described two ways (a municipality and the city it belongs to, say), and the form needs the right one
 * for the contract. The model copies what is printed, so it cannot see this: the city/area value stays as
 * printed on the supply line, its confidence is lowered to MEDIUM, and an issue shows the user the other
 * value.
 *
 * <p>Streets and areas are compared word by word, ignoring case, accents, spaces and punctuation
 * ("ΑΓ.ΑΝΑΡΓΥΡΟΙ" and "Αγ. Ανάργυροι" are the same). A word also matches a longer word it begins, so an
 * abbreviation matches the full word (ΑΓ. and ΑΓΙΟΙ) and a name matches its genitive (ΘΕΣΣΑΛΟΝΙΚΗ and
 * ΘΕΣΣΑΛΟΝΙΚΗΣ, ΠΕΡΙΣΤΕΡΙ and ΠΕΡΙΣΤΕΡΙΟΥ); numbers must be equal. Endings that change the stem
 * (ΑΝΑΡΓΥΡΟΙ and ΑΝΑΡΓΥΡΩΝ) still count as different: the check then asks the user once too often,
 * never too seldom. Postal codes are compared as 5 digits.
 */
public final class SupplyAddressCrossCheck {

    private static final Pattern WORD = Pattern.compile("\\p{L}+|\\p{N}+");
    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");
    /** The shortest abbreviation taken as the start of a word: one letter would match too much. */
    private static final int SHORTEST_ABBREVIATION = 2;

    /** The bill to show, with the city/area confidence lowered if needed, and the issue, if any. */
    public record Outcome(ExtractedBill bill, Optional<ValidationIssue> issue) {

        public Outcome {
            Objects.requireNonNull(bill, "bill");
            Objects.requireNonNull(issue, "issue");
        }
    }

    public Outcome check(ExtractedBill bill) {
        Objects.requireNonNull(bill, "bill");
        Optional<String> otherArea = bill.mailingAddress().flatMap(mailing -> differingArea(bill, mailing));
        if (otherArea.isEmpty()) {
            return new Outcome(bill, Optional.empty());
        }
        ExtractedBill lowered = bill.with(FormField.CITY_AREA, bill.cityArea().withConfidenceAtMost(Confidence.MEDIUM));
        ValidationIssue issue = new ValidationIssue(FormField.CITY_AREA, IssueCode.AREA_DIFFERS_FROM_MAILING_ADDRESS,
                Map.of("otherArea", otherArea.get()));
        return new Outcome(lowered, Optional.of(issue));
    }

    /** The mailing address's area, if it differs from the supply address's while street and postal code match. */
    private static Optional<String> differingArea(ExtractedBill bill, MailingAddress mailing) {
        Optional<String> supplyStreet = bill.streetAddress().value();
        Optional<String> supplyPostalCode = bill.postalCode().value().flatMap(PostalCodeValidator::canonical);
        Optional<String> supplyArea = bill.cityArea().value();
        Optional<String> mailingPostalCode = mailing.postalCode().flatMap(PostalCodeValidator::canonical);
        if (supplyStreet.isEmpty() || supplyPostalCode.isEmpty() || supplyArea.isEmpty()
                || mailing.streetAddress().isEmpty() || mailingPostalCode.isEmpty() || mailing.cityArea().isEmpty()) {
            return Optional.empty();
        }
        boolean sameStreet = sameWords(supplyStreet.get(), mailing.streetAddress().get());
        boolean samePostalCode = supplyPostalCode.equals(mailingPostalCode);
        boolean sameArea = sameWords(supplyArea.get(), mailing.cityArea().get());
        return sameStreet && samePostalCode && !sameArea ? mailing.cityArea() : Optional.empty();
    }

    private static boolean sameWords(String a, String b) {
        List<String> wordsOfA = words(a);
        List<String> wordsOfB = words(b);
        if (wordsOfA.size() != wordsOfB.size()) {
            return false;
        }
        for (int i = 0; i < wordsOfA.size(); i++) {
            if (!sameWord(wordsOfA.get(i), wordsOfB.get(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameWord(String a, String b) {
        if (a.equals(b)) {
            return true;
        }
        String shorter = a.length() <= b.length() ? a : b;
        String longer = a.length() <= b.length() ? b : a;
        boolean letters = Character.isLetter(shorter.charAt(0)) && Character.isLetter(longer.charAt(0));
        return letters && shorter.length() >= SHORTEST_ABBREVIATION && longer.startsWith(shorter);
    }

    /** Upper case, without accents, split into runs of letters and runs of digits. */
    private static List<String> words(String text) {
        String plain = COMBINING_MARKS.matcher(Normalizer.normalize(text, Normalizer.Form.NFD)).replaceAll("");
        return WORD.matcher(plain.toUpperCase(Locale.ROOT)).results().map(MatchResult::group).toList();
    }
}
