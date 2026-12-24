package com.orivo.OS.service;

import java.util.UUID;

/**
 * Appendix PDF of a Change Request (US-27-BE-2, SD-epic-4-change-request §4.2): generation (after the price
 * confirmation commits, or an admin retry) and authenticated streaming. Facade without a transaction; the generation
 * runs in {@link ChangeRequestAppendixTx} ({@code REQUIRES_NEW}).
 *
 * @author Claude Code
 */
public interface ChangeRequestAppendixService {

    /**
     * Generates the appendix of a CR at {@code CONFIRM_PRICE_CONFIRMED} / {@code CONFIRM_CONTRACT_GENERATING}, or
     * again when it is unsigned and from before US-116 (revision 0). Once generated the CR waits for the identity
     * verification and a further call is refused with {@code INVALID_STEP}.
     *
     * @param crId    the CR ID
     * @param actorId the user who triggered it (owner on confirmation, admin on retry); used for the activity row
     * @throws com.orivo.OS.exception.AppException {@code CHANGE_REQUEST_NOT_FOUND}, {@code PROJECT_CANCELLED},
     *         {@code CHANGE_REQUEST_CLOSED}, {@code INVALID_STEP}, {@code APPENDIX_TEMPLATE_MISSING},
     *         {@code CONTRACT_GENERATION_FAILED}
     */
    void generate(UUID crId, UUID actorId);

    /**
     * Reads the generated appendix PDF of a CR.
     *
     * @param crId the CR ID
     * @return the PDF bytes and the download file name {@code {projectCode}-{CR-0n}-appendix.pdf}
     * @throws com.orivo.OS.exception.AppException {@code CHANGE_REQUEST_NOT_FOUND} (unknown CR, admin path),
     *         {@code APPENDIX_NOT_FOUND} (no file yet or missing object)
     */
    AppendixFile getPdf(UUID crId);

    /**
     * An appendix PDF ready to stream.
     *
     * @param content  PDF bytes
     * @param fileName download file name
     */
    record AppendixFile(byte[] content, String fileName) {
    }
}
