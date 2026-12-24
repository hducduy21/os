package com.orivo.OS.service.impl;

import com.orivo.OS.dto.request.CustomerSignRequest;
import com.orivo.OS.dto.request.IdentityVerificationRequest;
import com.orivo.OS.dto.request.OrivoSignRequest;
import com.orivo.OS.dto.response.SignCodeResponse;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.ChangeRequestSigningService;
import com.orivo.OS.service.ChangeRequestSigningTx;
import com.orivo.OS.service.ClientInfo;
import com.orivo.OS.service.CustomerSignValidator;
import com.orivo.OS.service.CustomerSignValidator.ValidatedSign;
import com.orivo.OS.service.IdentityVerificationInput;
import com.orivo.OS.service.SignCodeService;
import com.orivo.OS.service.SignatureImageValidator;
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
    private final SignCodeService signCodeService;

    /**
     * {@inheritDoc}
     */
    @Override
    public SignCodeResponse requestSignCode(UUID crId, UUID actorId, String clientIp) {
        return signCodeService.sendForAppendix(crId, actorId, clientIp);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void customerSign(UUID crId, UUID actorId, CustomerSignRequest request, ClientInfo client) {
        log.info("customerSign - start: cr={}", crId);
        ValidatedSign sign = customerSignValidator.validate(request);
        String otpCode = SignCodeService.requireWellFormed(request.getOtpCode());
        signCodeService.verifyForAppendix(crId, actorId, otpCode);
        try {
            signingTx.customerSign(crId, actorId, sign.png(), sign.signPlace(), otpCode, client);
        } catch (AppException e) {
            if (e.getErrorCode() == ErrorCode.DOCUMENT_CHANGED) {
                throw signCodeService.documentChanged(crId, e);
            }
            throw e;
        }
        log.info("customerSign - end: cr={}", crId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean verifyIdentity(UUID crId, UUID adminId, IdentityVerificationRequest request) {
        log.info("verifyIdentity - start: cr={}", crId);
        IdentityVerificationInput input = IdentityVerificationInput.from(request);
        boolean recorded = signingTx.verifyIdentity(crId, adminId, input);
        log.info("verifyIdentity - end: cr={} recorded={}", crId, recorded);
        return recorded;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void orivoSign(UUID crId, UUID adminId, OrivoSignRequest request) {
        log.info("orivoSign - start: cr={}", crId);
        byte[] png = SignatureImageValidator.validate(request == null ? null : request.getSignatureImage());
        signingTx.orivoSign(crId, adminId, png);
        log.info("orivoSign - end: cr={}", crId);
    }
}
