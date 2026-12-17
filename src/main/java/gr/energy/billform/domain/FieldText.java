package gr.energy.billform.domain;

import java.util.regex.Pattern;

/**
 * Normalises the text of a form value: a zero-width space, which marks a break between words, becomes a
 * space; other invisible format characters are removed (soft hyphens, byte-order and direction marks,
 * which copying from a PDF or a web page can bring along); every run of whitespace (line breaks and
 * non-breaking spaces included) becomes one space; and the ends are trimmed. Used for both model output and user input, so the two compare equal when only the spacing
 * differs, and a value that looks right is never rejected for a character nobody can see.
 */
final class FieldText {

    private static final String ZERO_WIDTH_SPACE = "\u200B";
    private static final Pattern INVISIBLE = Pattern.compile("\\p{Cf}+");
    private static final Pattern WHITESPACE_RUN = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);

    private FieldText() {
    }

    static String normalize(String value) {
        if (value == null) {
            return "";
        }
        String visible = INVISIBLE.matcher(value.replace(ZERO_WIDTH_SPACE, " ")).replaceAll("");
        return WHITESPACE_RUN.matcher(visible).replaceAll(" ").strip();
    }
}
