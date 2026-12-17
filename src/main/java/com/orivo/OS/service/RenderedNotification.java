package com.orivo.OS.service;

/**
 * Rendered in-app text of a notification, already cut to the column sizes.
 *
 * @param title the title (<= 255 code points)
 * @param body  the body (<= 1000 code points)
 * @author Claude Code
 */
public record RenderedNotification(String title, String body) {
}
