package com.fis.OS.controller;

import com.fis.OS.dto.request.CustomerSignRequest;
import com.fis.OS.dto.request.SignerInfoRequest;
import com.fis.OS.dto.response.ApiResponse;
import com.fis.OS.dto.response.ProjectDetailResponse;
import com.fis.OS.entity.SignerInfo;
import com.fis.OS.entity.User;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.service.ContractService;
import com.fis.OS.service.ContractService.ContractFile;
import com.fis.OS.service.ContractSigningTx;
import com.fis.OS.service.ProjectService;
import com.fis.OS.service.SignerInfoValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Contract of a project for its owner and admins (US-38, SD-epic-3 §5.2, §6.2): inline view of the generated
 * PDF, the owner's "regenerate with signer information" and the owner's signature (US-21).
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api/projects/{id}/contract")
@RequiredArgsConstructor
@Slf4j
public class ContractController {

    static final MediaType PDF = MediaType.APPLICATION_PDF;

    private final ContractService contractService;
    private final ProjectService projectService;
    private final ContractSigningTx contractSigningTx;

    /**
     * Streams the project's contract PDF (no storage URL or key is exposed). Owner or ADMIN only. Inline by default;
     * {@code ?download=true} returns it as an attachment named {@code {contractNumber}.pdf} (US-23, SD-epic-3 §22.4).
     * A non-boolean {@code download} value -> 400 {@code INVALID_REQUEST_PARAMETER}.
     *
     * @param id       the project ID
     * @param download whether to send {@code Content-Disposition: attachment} instead of {@code inline}
     * @return the PDF bytes
     */
    @GetMapping
    @PreAuthorize("@resourceAccess.canAccessProject(#id, authentication)")
    public ResponseEntity<byte[]> viewContract(@PathVariable UUID id,
                                               @RequestParam(defaultValue = "false") boolean download) {
        log.info("viewContract - start: project={} download={}", id, download);
        ContractFile file = contractService.getContractPdf(id);
        ContentDisposition disposition = (download ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename(file.fileName()).build();
        log.info("viewContract - end: project={}", id);
        return ResponseEntity.ok()
                .contentType(PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .cacheControl(CacheControl.noStore())
                .body(file.content());
    }

    /**
     * Validates the owner's signer information and regenerates the contract with it. Owner only (ADMIN and other
     * customers 403).
     *
     * @param id             the project ID
     * @param request        the signer information
     * @param authentication the current authentication (principal is the calling {@link User})
     * @return the refreshed project detail
     */
    @PostMapping("/regenerate")
    @PreAuthorize("hasRole('CUSTOMER') and @resourceAccess.canAccessProject(#id, authentication)")
    public ResponseEntity<ApiResponse<ProjectDetailResponse>> regenerateContract(
            @PathVariable UUID id,
            @RequestBody(required = false) SignerInfoRequest request,
            Authentication authentication) {
        log.info("regenerateContract - start: project={}", id);
        if (!(authentication.getPrincipal() instanceof User caller)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        SignerInfo signerInfo = SignerInfoValidator.normalize(request);
        contractService.regenerate(id, caller.getId(), signerInfo);
        ProjectDetailResponse project = projectService.getProjectById(id);
        log.info("regenerateContract - end: project={}", id);
        return ResponseEntity.ok(ApiResponse.success(project, "Contract regenerated successfully"));
    }

    /**
     * Signs the contract as the project owner: signature PNG at {@code cus_sign_place}, place of signing at
     * {@code sign_place}, step -> {@code CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION}, admins notified (US-21).
     * Owner only (ADMIN and other customers 403).
     *
     * @param id             the project ID
     * @param request        the signature request
     * @param authentication the current authentication (principal is the calling {@link User})
     * @return the refreshed project detail ({@code contract.signPlace} set)
     */
    @PostMapping("/customer-sign")
    @PreAuthorize("hasRole('CUSTOMER') and @resourceAccess.canAccessProject(#id, authentication)")
    public ResponseEntity<ApiResponse<ProjectDetailResponse>> customerSign(
            @PathVariable UUID id,
            @RequestBody(required = false) CustomerSignRequest request,
            Authentication authentication) {
        log.info("customerSign - start: project={}", id);
        if (!(authentication.getPrincipal() instanceof User caller)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        contractService.customerSign(id, caller.getId(), request);
        ProjectDetailResponse project = projectService.getProjectById(id);
        log.info("customerSign - end: project={}", id);
        return ResponseEntity.ok(ApiResponse.success(project, "Contract signed successfully"));
    }

    /**
     * Records the owner's identity-verification request at step
     * {@code CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION} (US-22). Idempotent: a repeated call keeps the first
     * request time and returns the same body. Owner only (ADMIN and other customers 403). The step is not changed.
     *
     * @param id             the project ID
     * @param authentication the current authentication (principal is the calling {@link User})
     * @return the refreshed project detail ({@code identityVerificationRequestedAt} set)
     */
    @PostMapping("/identity-verification-request")
    @PreAuthorize("hasRole('CUSTOMER') and @resourceAccess.canAccessProject(#id, authentication)")
    public ResponseEntity<ApiResponse<ProjectDetailResponse>> requestIdentityVerification(
            @PathVariable UUID id,
            Authentication authentication) {
        log.info("requestIdentityVerification - start: project={}", id);
        if (!(authentication.getPrincipal() instanceof User caller)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        contractSigningTx.requestIdentityVerification(id, caller.getId());
        ProjectDetailResponse project = projectService.getProjectById(id);
        log.info("requestIdentityVerification - end: project={}", id);
        return ResponseEntity.ok(ApiResponse.success(project, "Identity verification requested"));
    }
}
