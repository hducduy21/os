package com.orivo.OS.service;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.orivo.OS.dto.response.ProgressError;
import com.orivo.OS.exception.ProgressValidationException;
import org.springframework.stereotype.Component;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/**
 * Parses the bytes of an uploaded progress file into a JSON tree (US-62): UTF-8 only (a leading BOM is tolerated),
 * duplicate keys and trailing content rejected. Failures raise {@link ProgressValidationException} with one error at
 * path {@code $} (no content echoed). Pure.
 *
 * @author Claude Code
 */
@Component
public class ProgressJsonReader {

    private static final byte[] UTF8_BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    /**
     * Decodes and parses the file content.
     *
     * @param bytes the raw file bytes
     * @return the parsed JSON root (never null)
     * @throws ProgressValidationException when the content is not UTF-8 or not valid JSON
     */
    public JsonNode read(byte[] bytes) {
        byte[] content = stripBom(bytes);
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(content))
                    .toString();
        } catch (CharacterCodingException e) {
            throw invalid("The file must be UTF-8 encoded");
        }
        if (text.isBlank()) {
            throw invalid("The file is not valid JSON");
        }
        try {
            JsonNode root = MAPPER.readTree(text);
            if (root == null || root.isMissingNode()) {
                throw invalid("The file is not valid JSON");
            }
            return root;
        } catch (JsonProcessingException e) {
            JsonLocation loc = e.getLocation();
            String where = loc != null && loc.getLineNr() > 0
                    ? " (line " + loc.getLineNr() + ", column " + loc.getColumnNr() + ")"
                    : "";
            throw invalid("The file is not valid JSON" + where);
        }
    }

    static byte[] stripBom(byte[] bytes) {
        if (bytes.length >= UTF8_BOM.length && bytes[0] == UTF8_BOM[0] && bytes[1] == UTF8_BOM[1]
                && bytes[2] == UTF8_BOM[2]) {
            return Arrays.copyOfRange(bytes, UTF8_BOM.length, bytes.length);
        }
        return bytes;
    }

    private static ProgressValidationException invalid(String message) {
        return new ProgressValidationException(List.of(new ProgressError("$", message)));
    }
}
