package com.orivo.OS.entity.json;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;

import java.io.IOException;
import java.time.LocalDateTime;

/**
 * ISO-8601 text (de)serializers for {@link LocalDateTime} values inside JSON columns. Hibernate's default JSON
 * {@code FormatMapper} is a plain Jackson 2 {@code ObjectMapper} without the java.time module, so a
 * {@code LocalDateTime} field of a {@code @JdbcTypeCode(SqlTypes.JSON)} value object must use these
 * (e.g. {@code SignerInfo.updatedAt}). The stored form ({@code 2026-12-05T10:15:30}) is the same one Jackson 3
 * writes natively, so the data stays readable if the mapper changes.
 *
 * @author Claude Code
 */
public final class IsoLocalDateTimeJson {

    private IsoLocalDateTimeJson() {
    }

    /**
     * Writes a {@link LocalDateTime} as ISO-8601 text.
     *
     * @author Claude Code
     */
    public static final class Serializer extends JsonSerializer<LocalDateTime> {
        /**
         * Writes the value as ISO-8601 text.
         *
         * @param value     the value, never null (nulls are written by Jackson itself)
         * @param gen       the generator
         * @param providers the serializer provider
         * @throws IOException on write failure
         */
        @Override
        public void serialize(LocalDateTime value, JsonGenerator gen, SerializerProvider providers)
                throws IOException {
            gen.writeString(value.toString());
        }
    }

    /**
     * Reads a {@link LocalDateTime} from ISO-8601 text; blank text gives null.
     *
     * @author Claude Code
     */
    public static final class Deserializer extends JsonDeserializer<LocalDateTime> {
        /**
         * Parses ISO-8601 text.
         *
         * @param parser  the parser positioned on the value
         * @param context the deserialization context
         * @return the parsed value, or null for blank text
         * @throws IOException on read failure or unparsable text
         */
        @Override
        public LocalDateTime deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            String text = parser.getValueAsString();
            if (text == null || text.isBlank()) {
                return null;
            }
            try {
                return LocalDateTime.parse(text.trim());
            } catch (java.time.format.DateTimeParseException e) {
                return (LocalDateTime) context.handleWeirdStringValue(LocalDateTime.class, text,
                        "not an ISO-8601 local date-time");
            }
        }
    }
}
