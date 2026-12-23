package com.orivo.OS.repository;

import com.orivo.OS.entity.SignatureEvidence;
import org.springframework.data.repository.Repository;

import java.util.UUID;

/**
 * Insert-only access to {@link SignatureEvidence} (US-119). Extends the bare {@link Repository} on purpose: there is no
 * update or delete method to call.
 *
 * @author Claude Code
 */
public interface SignatureEvidenceRepository extends Repository<SignatureEvidence, UUID> {

    /**
     * Inserts the evidence of one signature.
     *
     * @param evidence the new row, without an id
     * @return the stored row
     */
    SignatureEvidence save(SignatureEvidence evidence);
}
