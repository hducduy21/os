package com.orivo.OS.service;

/**
 * Builds chat channel display names that always fit {@code chat_channels.name} (VARCHAR(255)).
 * A project name may itself be 255 characters long, so {@code "Project: " + name} is shortened
 * with a trailing ellipsis instead of overflowing the column (BUG-057).
 *
 * @author Claude Code
 */
public final class ChatChannelNames {

    /** Maximum length of {@code chat_channels.name}. */
    public static final int MAX_LENGTH = 255;

    /** Prefix of PROJECT channel names. */
    public static final String PROJECT_PREFIX = "Project: ";

    private static final String ELLIPSIS = "…";

    private ChatChannelNames() {
    }

    /**
     * Returns the PROJECT channel name for a project name: {@code "Project: " + name}, cut to at most
     * {@link #MAX_LENGTH} UTF-16 chars (ending in {@code …}) when longer; a surrogate pair is never split.
     *
     * @param projectName the project name (null treated as empty)
     * @return the channel name, at most 255 characters
     */
    public static String forProject(String projectName) {
        return fit(PROJECT_PREFIX + (projectName == null ? "" : projectName));
    }

    /**
     * Shortens a name to at most {@link #MAX_LENGTH} chars, replacing the tail with {@code …}.
     *
     * @param name the full name (non-null)
     * @return the name unchanged when it fits, otherwise the shortened name
     */
    static String fit(String name) {
        if (name.length() <= MAX_LENGTH) {
            return name;
        }
        int end = MAX_LENGTH - ELLIPSIS.length();
        if (Character.isHighSurrogate(name.charAt(end - 1))) {
            end--;
        }
        return name.substring(0, end) + ELLIPSIS;
    }
}
