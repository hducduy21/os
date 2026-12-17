package com.orivo.OS.controller.support;

import java.beans.PropertyEditorSupport;
import java.util.Objects;

/**
 * Property editor that binds a request parameter to an enum constant strictly: the text must be the exact,
 * case-sensitive constant name. Unlike Spring's default {@code StringToEnumConverterFactory}, an empty value is
 * rejected instead of being turned into {@code null}, and surrounding whitespace is not trimmed.
 * <p>
 * A rejected value raises {@link IllegalArgumentException}, which Spring wraps into a
 * {@code MethodArgumentTypeMismatchException}, mapped by the global handler to 400 {@code INVALID_REQUEST_PARAMETER}.
 * An absent parameter never reaches the editor, so {@code required = false} parameters still resolve to {@code null}.
 *
 * @param <E> the enum type
 * @author Claude Code
 */
public class StrictEnumPropertyEditor<E extends Enum<E>> extends PropertyEditorSupport {

    private final Class<E> enumType;

    /**
     * Creates an editor for the given enum type.
     *
     * @param enumType the enum class to bind to
     */
    public StrictEnumPropertyEditor(Class<E> enumType) {
        this.enumType = Objects.requireNonNull(enumType, "enumType");
    }

    /**
     * Converts the text into the matching enum constant.
     *
     * @param text the raw parameter value
     * @throws IllegalArgumentException when the text is null, empty or not an exact constant name
     */
    @Override
    public void setAsText(String text) {
        if (text == null || text.isEmpty()) {
            throw new IllegalArgumentException("Empty value for " + enumType.getSimpleName());
        }
        setValue(Enum.valueOf(enumType, text));
    }

    /**
     * Returns the constant name of the current value, or an empty string when no value is set.
     *
     * @return the text form of the value
     */
    @Override
    public String getAsText() {
        Object value = getValue();
        return value == null ? "" : ((Enum<?>) value).name();
    }
}
