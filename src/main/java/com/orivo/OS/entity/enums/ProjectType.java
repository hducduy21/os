package com.orivo.OS.entity.enums;

/**
 * Category of tech product being commissioned.
 *
 * @author Claude Code
 */
public enum ProjectType {
    /** Landing page, corporate, e-commerce, web app, etc. */
    WEBSITE,
    /** Internal tools, admin panels, dashboards. */
    TOOLS,
    /** Zalo, Telegram, or other messaging-platform bot. */
    BOT,
    /** Google Sheets / Excel automation with business logic. */
    SHEET_APP,
    /** iOS / Android native or cross-platform app. */
    MOBILE_APP,
    /** Any other tech product. */
    OTHER
}
