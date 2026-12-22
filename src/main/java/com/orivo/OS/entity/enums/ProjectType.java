package com.orivo.OS.entity.enums;

/**
 * Category of tech product being commissioned.
 *
 * @author Claude Code
 */
public enum ProjectType {
    /** Web app: web systems, SaaS, customer portals (older rows may be any kind of website). */
    WEBSITE,
    /** Website and online store: landing page, company website, online shop (FIX-2). */
    BUSINESS_SITE,
    /** Management system: CRM, ERP, POS, inventory, internal tools. */
    TOOLS,
    /** AI and chatbot: Zalo/Telegram chatbot, AI assistant, automation. */
    BOT,
    /** Google Sheets / Excel automation. Retired (FIX-2): not offered for new requests, still accepted and shown. */
    SHEET_APP,
    /** iOS / Android native or cross-platform app. */
    MOBILE_APP,
    /** Any other tech product. */
    OTHER
}
