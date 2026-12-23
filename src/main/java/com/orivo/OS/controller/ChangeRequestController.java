package com.orivo.OS.controller;

import com.orivo.OS.dto.request.ChangeRequestPriceDecisionRequest;
import com.orivo.OS.dto.request.CustomerSignRequest;
import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.dto.response.ChangeRequestDetail;
import com.orivo.OS.dto.response.ChangeRequestSummary;
import com.orivo.OS.dto.response.SignCodeResponse;
import com.orivo.OS.entity.User;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.ChangeRequestAppendixService;
import com.orivo.OS.service.ChangeRequestAppendixService.AppendixFile;
import com.orivo.OS.service.ChangeRequestPriceService;
import com.orivo.OS.service.ChangeRequestService;
import com.orivo.OS.service.ChangeRequestSigningService;
import com.orivo.OS.service.ChangeRequestService.AttachmentFile;
import com.orivo.OS.service.ChangeRequestWorkflowService;
import com.orivo.OS.service.ClientInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/**
 * Change Requests of a project for its owner and admins (epic-4, SD-epic-4-change-request §7): creation by the
 * owner, the read endpoints, the owner's withdrawal and price decision. No business logic here.
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Slf4j
public class ChangeRequestController {

    private final ChangeRequestService changeRequestService;
    private final ChangeRequestWorkflowService workflowService;
    private final ChangeRequestPriceService priceService;
    private final ChangeRequestAppendixService appendixService;
    private final ChangeRequestSigningService signingService;

    /**
     * Creates a Change Request on the caller's project (US-24). Owner only (ADMIN and other customers 403,
     * anonymous 401). Multipart fields {@code title}, {@code description} and optional {@code files} parts;
     * {@code consumes} is intentionally not restricted and every part is optional so missing values reach the
     * service's validation (400 {@code VALIDATION_ERROR}) instead of a framework error.
     *
     * @param id             the project ID
     * @param title          the CR title (<= 255 characters)
     * @param description    the CR description (<= 10000 characters)
     * @param files          optional attachments (<= 10; PNG, JPEG, PDF; <= 20 MB each)
     * @param authentication the current authentication (principal is the calling {@link User})
     * @return 201 with the created CR
     */
    @PostMapping("/projects/{id}/change-requests")
    @PreAuthorize("hasRole('CUSTOMER') and @resourceAccess.canAccessProject(#id, authentication)")
    public ResponseEntity<ApiResponse<ChangeRequestDetail>> createChangeRequest(
            @PathVariable UUID id,
            @RequestParam(value = "title", required = false) String title,
            @RequestParam(value = "description", required = false) String description,
            @RequestPart(value = "files", required = false) List<MultipartFile> files,
            Authentication authentication) {
        log.info("createChangeRequest - start: project={}", id);
        ChangeRequestDetail detail = changeRequestService.create(id, callerId(authentication), title, description,
                files);
        log.info("createChangeRequest - end: project={} cr={}", id, detail.getId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(detail, "Change request created"));
    }

    /**
     * Lists the Change Requests of a project, newest first (US-24). Owner or ADMIN (other customers 403,
     * anonymous 401); unknown project -> admin 404 {@code PROJECT_NOT_FOUND}, customer 403. Also for CANCELLED
     * projects.
     *
     * @param id the project ID
     * @return the CR summaries
     */
    @GetMapping("/projects/{id}/change-requests")
    @PreAuthorize("@resourceAccess.canAccessProject(#id, authentication)")
    public ResponseEntity<ApiResponse<List<ChangeRequestSummary>>> listChangeRequests(@PathVariable UUID id) {
        log.info("listChangeRequests - start: project={}", id);
        List<ChangeRequestSummary> list = changeRequestService.listForProject(id);
        log.info("listChangeRequests - end: project={}", id);
        return ResponseEntity.ok(ApiResponse.success(list, "Change requests retrieved"));
    }

    /**
     * Returns one Change Request with its attachments (US-24). Owner of its project or ADMIN; unknown or foreign
     * CR -> customer 403, admin 404 {@code CHANGE_REQUEST_NOT_FOUND}. Also for closed CRs and CANCELLED projects
     * ({@code projectCancelled} true).
     *
     * @param crId the CR ID
     * @return the CR detail
     */
    @GetMapping("/change-requests/{crId}")
    @PreAuthorize("@resourceAccess.canAccessChangeRequest(#crId, authentication)")
    public ResponseEntity<ApiResponse<ChangeRequestDetail>> getChangeRequest(@PathVariable UUID crId) {
        log.info("getChangeRequest - start: cr={}", crId);
        ChangeRequestDetail detail = changeRequestService.getDetail(crId);
        log.info("getChangeRequest - end: cr={}", crId);
        return ResponseEntity.ok(ApiResponse.success(detail, "Change request retrieved"));
    }

    /**
     * Streams one attachment of a Change Request (US-24) with its stored content type, inline, with the
     * sanitized file name and {@code Cache-Control: no-store}. Same access as the CR detail; an unknown id or an
     * attachment of another CR -> 404 {@code CHANGE_REQUEST_ATTACHMENT_NOT_FOUND}; missing object -> 404
     * {@code STORAGE_OBJECT_NOT_FOUND}.
     *
     * @param crId         the CR ID
     * @param attachmentId the attachment ID
     * @return the file bytes
     */
    @GetMapping("/change-requests/{crId}/attachments/{attachmentId}")
    @PreAuthorize("@resourceAccess.canAccessChangeRequest(#crId, authentication)")
    public ResponseEntity<byte[]> getChangeRequestAttachment(@PathVariable UUID crId,
                                                             @PathVariable UUID attachmentId) {
        log.info("getChangeRequestAttachment - start: cr={} attachment={}", crId, attachmentId);
        AttachmentFile file = changeRequestService.getAttachment(crId, attachmentId);
        ContentDisposition disposition = ContentDisposition.inline()
                .filename(file.fileName(), StandardCharsets.UTF_8).build();
        log.info("getChangeRequestAttachment - end: cr={} attachment={}", crId, attachmentId);
        return ResponseEntity.ok()
                .contentType(mediaTypeOf(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .cacheControl(CacheControl.noStore())
                .body(file.content());
    }

    /**
     * Streams the appendix PDF of a Change Request (US-27; download US-30). Same access as the CR detail (owner or
     * ADMIN; other customers 403, anonymous 401). Inline by default; {@code ?download=true} -> attachment named
     * {@code {projectCode}-{CR-0n}-appendix.pdf}; {@code Cache-Control: no-store}. No appendix yet or missing object
     * -> 404 {@code APPENDIX_NOT_FOUND}; a non-boolean {@code download} -> 400 {@code INVALID_REQUEST_PARAMETER}.
     *
     * @param crId     the CR ID
     * @param download whether to send {@code Content-Disposition: attachment} instead of {@code inline}
     * @return the PDF bytes
     */
    @GetMapping("/change-requests/{crId}/appendix")
    @PreAuthorize("@resourceAccess.canAccessChangeRequest(#crId, authentication)")
    public ResponseEntity<byte[]> getChangeRequestAppendix(@PathVariable UUID crId,
                                                           @RequestParam(defaultValue = "false") boolean download) {
        log.info("getChangeRequestAppendix - start: cr={} download={}", crId, download);
        AppendixFile file = appendixService.getPdf(crId);
        // ASCII name (generated project code + CR code): plain filename="..." as for the contract download
        ContentDisposition disposition = (download ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename(file.fileName()).build();
        log.info("getChangeRequestAppendix - end: cr={}", crId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .cacheControl(CacheControl.noStore())
                .body(file.content());
    }

    /**
     * Withdraws a Change Request (US-25): owner only ({@code hasRole('CUSTOMER')} + access to the CR, owner
     * re-checked under the CR lock; ADMIN and other customers 403, anonymous 401). Allowed at every step before signing
     * (not {@code BUILD}/{@code HANDOVER}, US-67); the CR becomes CANCELLED "Withdrawn by customer". No body.
     *
     * @param crId           the CR ID
     * @param authentication the current authentication (principal is the calling {@link User})
     * @return 200 with the withdrawn CR
     */
    @PostMapping("/change-requests/{crId}/withdraw")
    @PreAuthorize("hasRole('CUSTOMER') and @resourceAccess.canAccessChangeRequest(#crId, authentication)")
    public ResponseEntity<ApiResponse<ChangeRequestDetail>> withdrawChangeRequest(@PathVariable UUID crId,
                                                                                 Authentication authentication) {
        log.info("withdrawChangeRequest - start: cr={}", crId);
        workflowService.withdraw(crId, callerId(authentication));
        ChangeRequestDetail detail = changeRequestService.getDetail(crId);
        log.info("withdrawChangeRequest - end: cr={}", crId);
        return ResponseEntity.ok(ApiResponse.success(detail, "Change request withdrawn"));
    }

    /**
     * Records the owner's decision on the CR price (US-26): {@code CONFIRMED} or {@code RE_ESTIMATE}, with the
     * price and deposit being viewed (stale-price guard: different stored terms -> 409 {@code PRICE_CHANGED} with
     * the current terms). Owner only (ADMIN and other customers 403, anonymous 401).
     *
     * @param crId           the CR ID
     * @param request        the decision and the viewed terms
     * @param authentication the current authentication (principal is the calling {@link User})
     * @return 200 with the updated CR
     */
    @PostMapping("/change-requests/{crId}/price-confirmation")
    @PreAuthorize("hasRole('CUSTOMER') and @resourceAccess.canAccessChangeRequest(#crId, authentication)")
    public ResponseEntity<ApiResponse<ChangeRequestDetail>> decideChangeRequestPrice(
            @PathVariable UUID crId,
            @Valid @RequestBody ChangeRequestPriceDecisionRequest request,
            Authentication authentication) {
        log.info("decideChangeRequestPrice - start: cr={}", crId);
        priceService.decide(crId, callerId(authentication), request);
        ChangeRequestDetail detail = changeRequestService.getDetail(crId);
        log.info("decideChangeRequestPrice - end: cr={}", crId);
        return ResponseEntity.ok(ApiResponse.success(detail, "Change request price decision recorded"));
    }

    /**
     * Emails the owner a 6-digit code for signing the current appendix PDF (US-120); a previous code becomes void.
     * Owner only (ADMIN and other customers 403, anonymous 401). May take tens of seconds when the mail server is slow.
     *
     * @param crId           the CR ID
     * @param authentication the current authentication (principal is the calling {@link User})
     * @param httpRequest    the servlet request; {@code getRemoteAddr()} is the rate limit address
     * @return masked address, expiry and resend time, never the code
     */
    @PostMapping("/change-requests/{crId}/appendix/sign-code")
    @PreAuthorize("hasRole('CUSTOMER') and @resourceAccess.canAccessChangeRequest(#crId, authentication)")
    public ResponseEntity<ApiResponse<SignCodeResponse>> requestAppendixSignCode(
            @PathVariable UUID crId, Authentication authentication, HttpServletRequest httpRequest) {
        log.info("requestAppendixSignCode - start: cr={}", crId);
        SignCodeResponse response = signingService.requestSignCode(crId, callerId(authentication),
                httpRequest.getRemoteAddr());
        log.info("requestAppendixSignCode - end: cr={}", crId);
        return ResponseEntity.ok(ApiResponse.success(response, "Signing code sent"));
    }

    /**
     * Signs the CR appendix as the project owner (US-28): signature PNG at {@code cus_sign_place}, place of signing
     * at {@code sign_place}, step -> {@code CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN}, ACTIVE admins notified in-app. An admin
     * must have verified the identity for this appendix (else 400 {@code IDENTITY_NOT_VERIFIED}) and the request must
     * carry the code emailed for it (US-120).
     * Owner only (ADMIN and other customers 403, anonymous 401). No signer-info prerequisite (reused from
     * the project contract).
     *
     * @param crId           the CR ID
     * @param request        signature image, agreement flag, place of signing, emailed code
     * @param authentication the current authentication (principal is the calling {@link User})
     * @param httpRequest    the servlet request; address and {@code User-Agent} are kept as signature evidence
     * @return 200 with the updated CR
     */
    @PostMapping("/change-requests/{crId}/appendix/customer-sign")
    @PreAuthorize("hasRole('CUSTOMER') and @resourceAccess.canAccessChangeRequest(#crId, authentication)")
    public ResponseEntity<ApiResponse<ChangeRequestDetail>> customerSignAppendix(
            @PathVariable UUID crId,
            @RequestBody(required = false) CustomerSignRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest) {
        log.info("customerSignAppendix - start: cr={}", crId);
        signingService.customerSign(crId, callerId(authentication), request,
                ClientInfo.of(httpRequest.getRemoteAddr(), httpRequest.getHeader(HttpHeaders.USER_AGENT)));
        ChangeRequestDetail detail = changeRequestService.getDetail(crId);
        log.info("customerSignAppendix - end: cr={}", crId);
        return ResponseEntity.ok(ApiResponse.success(detail, "Change request appendix signed"));
    }

    private static MediaType mediaTypeOf(String contentType) {
        try {
            return contentType == null ? MediaType.APPLICATION_OCTET_STREAM : MediaType.parseMediaType(contentType);
        } catch (IllegalArgumentException e) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
    }

    private static UUID callerId(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof User caller)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        return caller.getId();
    }
}
