package com.orivo.OS.service;

/**
 * A rendered notification email (SD-epic-5 §7): one subject and the two parts of a
 * {@code multipart/alternative} message.
 *
 * @param subject  single-line subject (CR/LF and control characters removed), UTF-8
 * @param bodyText plain-text part
 * @param bodyHtml HTML part (inline CSS, no images, every user value escaped)
 * @author Claude Code
 */
public record RenderedEmail(String subject, String bodyText, String bodyHtml) {
}
