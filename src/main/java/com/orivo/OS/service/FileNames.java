package com.orivo.OS.service;

import java.text.Normalizer;
import java.util.regex.Pattern;

/**
 * Sanitises client-supplied file names before they are stored in the DB (US-12, SD-epic-1 §3 US-12).
 * The result is a display name only; storage keys never use it (see {@link StorageKeys}).
 * Epic-4 change-request attachments must reuse it.
 *
 * @author Claude Code
 */
public final class FileNames {

    /** Maximum length of a sanitised name, in code points ({@code VARCHAR(255)}). */
    public static final int MAX_LENGTH = 255;
    /** Name used when nothing printable is left. */
    public static final String FALLBACK = "file";
    /** Longest extension (with the dot, in code points) kept when a long name is shortened. */
    static final int MAX_KEPT_EXTENSION = 20;

    private static final Pattern WHITESPACE = Pattern.compile("[\\s\\p{Z}]+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern ONLY_DOTS = Pattern.compile("\\.+");

    private FileNames() {
    }

    /**
     * Sanitises an original file name: last path segment (split on {@code /} and {@code \}), NFC,
     * control / line-separator / bidi-override characters removed, whitespace runs collapsed to one space,
     * trimmed, at most {@link #MAX_LENGTH} code points (the extension is kept when shortening);
     * a blank or dots-only result becomes {@link #FALLBACK}.
     *
     * @param original the client-supplied name (may be null)
     * @return a safe, non-blank display name
     */
    public static String sanitize(String original) {
        if (original == null) {
            return FALLBACK;
        }
        String name = Normalizer.normalize(original, Normalizer.Form.NFC);
        name = lastSegment(name);
        name = removeUnsafeChars(name);
        name = WHITESPACE.matcher(name).replaceAll(" ").strip();
        if (name.isEmpty() || ONLY_DOTS.matcher(name).matches()) {
            return FALLBACK;
        }
        return truncate(name);
    }

    private static String lastSegment(String name) {
        int cut = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        return cut >= 0 ? name.substring(cut + 1) : name;
    }

    private static String removeUnsafeChars(String name) {
        StringBuilder out = new StringBuilder(name.length());
        name.codePoints()
                .filter(cp -> !isUnsafe(cp))
                .forEach(out::appendCodePoint);
        return out.toString();
    }

    private static boolean isUnsafe(int cp) {
        if (Character.isISOControl(cp)) {
            return true;
        }
        int type = Character.getType(cp);
        if (type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR) {
            return true;
        }
        // bidi embeddings/overrides/isolates can disguise the extension ("gnp.exe" shown as "exe.png")
        return (cp >= 0x202A && cp <= 0x202E) || (cp >= 0x2066 && cp <= 0x2069) || cp == 0x200E || cp == 0x200F;
    }

    private static String truncate(String name) {
        int length = name.codePointCount(0, name.length());
        if (length <= MAX_LENGTH) {
            return name;
        }
        int dot = name.lastIndexOf('.');
        String extension = dot > 0 ? name.substring(dot) : "";
        int extensionLength = extension.codePointCount(0, extension.length());
        if (extensionLength > MAX_KEPT_EXTENSION) {
            extension = "";
            extensionLength = 0;
        }
        String base = extension.isEmpty() ? name : name.substring(0, dot);
        int keep = MAX_LENGTH - extensionLength;
        String head = base.substring(0, base.offsetByCodePoints(0, Math.min(keep, base.codePointCount(0, base.length()))));
        String result = head.stripTrailing() + extension;
        return result.isBlank() ? FALLBACK : result;
    }
}
