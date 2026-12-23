package com.orivo.OS.controller;

import com.orivo.OS.dto.request.CustomerSignRequest;
import com.orivo.OS.dto.request.SignerInfoRequest;
import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.dto.response.ProjectDetailResponse;
import com.orivo.OS.dto.response.SignCodeResponse;
import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.entity.User;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.ClientInfo;
import com.orivo.OS.service.ContractService;
import com.orivo.OS.service.ContractService.ContractFile;
import com.orivo.OS.service.ProjectService;
import com.orivo.OS.service.SignerInfoValidator;
import jakarta.servlet.http.HttpServletRequest;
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
     * Validates the owner's signer information and regenerates the contract with it; the identity must then be verified
     * (again) before signing (US-116). Owner only (ADMIN and other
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
     * Emails the owner a 6-digit code for signing the current contract PDF (US-119); a previous code becomes void.
     * Owner only (ADMIN and other customers 403). May take tens of seconds when the mail server is slow.
     *
     * @param id             the project ID
     * @param authentication the current authentication (principal is the calling {@link User})
     * @param httpRequest    the servlet request; {@code getRemoteAddr()} is the rate limit address
     * @return masked address, expiry and resend time, never the code
     */
    @PostMapping("/sign-code")
    @PreAuthorize("hasRole('CUSTOMER') and @resourceAccess.canAccessProject(#id, authentication)")
    public ResponseEntity<ApiResponse<SignCodeResponse>> requestSignCode(
            @PathVariable UUID id, Authentication authentication, HttpServletRequest httpRequest) {
        log.info("requestSignCode - start: project={}", id);
        if (!(authentication.getPrincipal() instanceof User caller)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        SignCodeResponse response = contractService.requestSignCode(id, caller.getId(), httpRequest.getRemoteAddr());
        log.info("requestSignCode - end: project={}", id);
        return ResponseEntity.ok(ApiResponse.success(response, "Signing code sent"));
    }

    /**
     * Signs the contract as the project owner: signature PNG at {@code cus_sign_place}, place of signing at
     * {@code sign_place}, step -> {@code CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN}, admins notified (US-21). The identity
     * must be verified first (US-116) and the request must carry the emailed code (US-119).
     * Owner only (ADMIN and other customers 403).
     *
     * @param id             the project ID
     * @param request        the signature request
     * @param authentication the current authentication (principal is the calling {@link User})
     * @param httpRequest    the servlet request; address and {@code User-Agent} are kept as signature evidence
     * @return the refreshed project detail ({@code contract.signPlace} set)
     */
    @PostMapping("/customer-sign")
    @PreAuthorize("hasRole('CUSTOMER') and @resourceAccess.canAccessProject(#id, authentication)")
    public ResponseEntity<ApiResponse<ProjectDetailResponse>> customerSign(
            @PathVariable UUID id,
            @RequestBody(required = false) CustomerSignRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest) {
        log.info("customerSign - start: project={}", id);
        if (!(authentication.getPrincipal() instanceof User caller)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        contractService.customerSign(id, caller.getId(), request,
                ClientInfo.of(httpRequest.getRemoteAddr(), httpRequest.getHeader(HttpHeaders.USER_AGENT)));
        ProjectDetailResponse project = projectService.getProjectById(id);
        log.info("customerSign - end: project={}", id);
        return ResponseEntity.ok(ApiResponse.success(project, "Contract signed successfully"));
    }
}
