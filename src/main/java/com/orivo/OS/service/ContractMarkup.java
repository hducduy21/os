package com.orivo.OS.service;

import java.util.regex.Pattern;

/**
 * Escapes user/admin text for the contract template's {@code markup="html"} text fields (BUG-030). Jasper's
 * HTML markup processor would otherwise read {@code <}, {@code >} and {@code &} in a value as markup (text
 * lost, tags such as {@code <style forecolor=...>} applied). After escaping, the value prints literally and
 * each line break ({@code \r\n}, {@code \r}, {@code \n}) prints as a line break ({@code <br>}).
 *
 * <p>Only for values printed by HTML-markup fields: a value printed by a plain-text field must stay raw,
 * otherwise the entities would print as text (e.g. {@code &lt;}).
 *
 * @author Claude Code
 */
public final class ContractMarkup {

    private static final Pattern LINE_BREAK = Pattern.compile("\r\n|\r|\n");

    private ContractMarkup() {
    }

    /**
     * Escapes a value for an HTML-markup text field of the contract template.
     *
     * @param value raw text; may be null
     * @return the escaped text ({@code &}, {@code <}, {@code >}, {@code "}, {@code '} as entities, line breaks
     *         as {@code <br>}), or null when the value is null
     */
    public static String escapeHtml(String value) {
        if (value == null) {
            return null;
        }
        StringBuilder out = new StringBuilder(value.length() + 16);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#39;");
                default -> out.append(c);
            }
        }
        return LINE_BREAK.matcher(out).replaceAll("<br>");
    }
}
