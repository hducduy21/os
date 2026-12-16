package com.fis.OS.service.impl;

import com.fis.OS.dto.request.CustomerSignRequest;
import com.fis.OS.dto.request.FisSignRequest;
import com.fis.OS.service.ChangeRequestSigningService;
import com.fis.OS.service.ChangeRequestSigningTx;
import com.fis.OS.service.CustomerSignValidator;
import com.fis.OS.service.CustomerSignValidator.ValidatedSign;
import com.fis.OS.service.SignatureImageValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Default {@link ChangeRequestSigningService}: validators first (nothing loaded on error), then
 * {@link ChangeRequestSigningTx}. No transaction here.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChangeRequestSigningServiceImpl implements ChangeRequestSigningService {

    private final CustomerSignValidator customerSignValidator;
    private final ChangeRequestSigningTx signingTx;

    /**
     * {@inheritDoc}
     */
    @Override
    public void customerSign(UUID crId, UUID actorId, CustomerSignRequest request) {
        log.info("customerSign - start: cr={}", crId);
        ValidatedSign sign = customerSignValidator.validate(request);
        signingTx.customerSign(crId, actorId, sign.png(), sign.signPlace());
        log.info("customerSign - end: cr={}", crId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean verifyIdentity(UUID crId, UUID adminId) {
        log.info("verifyIdentity - start: cr={}", crId);
        boolean recorded = signingTx.verifyIdentity(crId, adminId);
        log.info("verifyIdentity - end: cr={} recorded={}", crId, recorded);
        return recorded;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void fisSign(UUID crId, UUID adminId, FisSignRequest request) {
        log.info("fisSign - start: cr={}", crId);
        byte[] png = SignatureImageValidator.validate(request == null ? null : request.getSignatureImage());
        signingTx.fisSign(crId, adminId, png);
        log.info("fisSign - end: cr={}", crId);
    }
}
