package com.orivo.OS.entity.enums;

/**
 * Legal or organisational type of the project owner.
 *
 * @author Claude Code
 */
public enum EntityType {
    /** Freelancer or private individual. */
    individual,
    /** Online shop / digital-only business. */
    shop,
    /** Physical store or service venue. */
    store,
    /** Restaurant, café, F&B establishment. */
    restaurant,
    /** Sole-proprietor household business (hộ kinh doanh). */
    household,
    /** Single-member company (DN 1 thành viên). */
    sole,
    /** Small enterprise &lt; 100 employees. */
    small,
    /** Medium enterprise 100–1 000 employees. */
    medium,
    /** Large enterprise &gt; 1 000 employees. */
    large
}
