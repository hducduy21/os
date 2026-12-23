package com.orivo.OS.controller;

import com.orivo.OS.dto.request.CancelChangeRequestRequest;
import com.orivo.OS.dto.request.IdentityVerificationRequest;
import com.orivo.OS.dto.request.OrivoSignRequest;
import com.orivo.OS.dto.request.RejectChangeRequestRequest;
import com.orivo.OS.dto.request.SetChangeRequestPriceRequest;
import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.dto.response.ChangeRequestDetail;
import com.orivo.OS.entity.User;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.ChangeRequestAppendixService;
import com.orivo.OS.service.ChangeRequestLifecycleService;
import com.orivo.OS.service.ChangeRequestPriceService;
import com.orivo.OS.service.ChangeRequestService;
import com.orivo.OS.service.ChangeRequestSigningService;
import com.orivo.OS.service.ChangeRequestWorkflowService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Admin actions on Change Requests (epic-4, SD-epic-4-change-request §7). ADMIN only through the
 * {@code /api/admin/**} rule of {@code SecurityConfig} (customer 403, anonymous 401). Each action is followed by a
 * re-read of the CR detail. No business logic here.
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api/admin/change-requests")
@RequiredArgsConstructor
@Slf4j
public class AdminChangeRequestController {

    private final ChangeRequestWorkflowService workflowService;
    private final ChangeRequestService changeRequestService;
    private final ChangeRequestPriceService priceService;
    private final ChangeRequestAppendixService appendixService;
    private final ChangeRequestSigningService signingService;
    private final ChangeRequestLifecycleService lifecycleService;

    /**
     * Starts the analysis of a CR (US-25): {@code REQUIREMENT_ANALYSIS} -> CONFIRM / {@code CONFIRM_PRICE_ESTIMATING}.
     *
     * @param crId           the CR ID
     * @param authentication the current authentication (principal is the acting admin {@link User})
     * @return 200 with the updated CR
     */
    @PostMapping("/{crId}/start-analysis")
    public ResponseEntity<ApiResponse<ChangeRequestDetail>> startAnalysis(@PathVariable UUID crId,
                                                                         Authentication authentication) {
        log.info("startAnalysis - start: cr={}", crId);
        workflowService.startAnalysis(crId, callerId(authentication));
        ChangeRequestDetail detail = changeRequestService.getDetail(crId);
        log.info("startAnalysis - end: cr={}", crId);
        return ResponseEntity.ok(ApiResponse.success(detail, "Change request analysis started"));
    }

    /**
     * Rejects a CR whose first price has not been sent (US-25), with a required reason (trimmed, <= 1000).
     *
     * @param crId           the CR ID
     * @param request        the rejection reason
     * @param authentication the current authentication (principal is the acting admin {@link User})
     * @return 200 with the rejected CR
     */
    @PostMapping("/{crId}/reject")
    public ResponseEntity<ApiResponse<ChangeRequestDetail>> reject(@PathVariable UUID crId,
                                                                  @Valid @RequestBody RejectChangeRequestRequest request,
                                                                  Authentication authentication) {
        log.info("reject - start: cr={}", crId);
        workflowService.reject(crId, callerId(authentication), request.getReason());
        ChangeRequestDetail detail = changeRequestService.getDetail(crId);
        log.info("reject - end: cr={}", crId);
        return ResponseEntity.ok(ApiResponse.success(detail, "Change request rejected"));
    }

    /**
     * Sends or re-sends the CR price and deposit (US-26): allowed at {@code CONFIRM_PRICE_ESTIMATING},
     * {@code CONFIRM_PRICE_WAITING_CONFIRMATION} and {@code CONFIRM_PRICE_RE_ESTIMATE}; the CR then waits for the
     * owner's decision.
     *
     * @param crId           the CR ID
     * @param request        the price and deposit (deposit null = 0)
     * @param authentication the current authentication (principal is the acting admin {@link User})
     * @return 200 with the updated CR
     */
    @PatchMapping("/{crId}/price")
    public ResponseEntity<ApiResponse<ChangeRequestDetail>> setPrice(@PathVariable UUID crId,
                                                                    @RequestBody SetChangeRequestPriceRequest request,
                                                                    Authentication authentication) {
        log.info("setPrice - start: cr={}", crId);
        priceService.setPrice(crId, callerId(authentication), request);
        ChangeRequestDetail detail = changeRequestService.getDetail(crId);
        log.info("setPrice - end: cr={}", crId);
        return ResponseEntity.ok(ApiResponse.success(detail, "Change request price sent"));
    }

    /**
     * Retries the appendix generation of a CR (US-27): allowed at {@code CONFIRM_PRICE_CONFIRMED} /
     * {@code CONFIRM_CONTRACT_GENERATING} (e.g. after a failed automatic generation), and for an unsigned appendix from
     * before US-116 (revision 0); idempotent through the step
     * guard (a second call -> 400 {@code INVALID_STEP}, no second notification). Errors of the generation pass
     * through ({@code APPENDIX_TEMPLATE_MISSING}, {@code CONTRACT_GENERATION_FAILED}).
     *
     * @param crId           the CR ID
     * @param authentication the current authentication (principal is the acting admin {@link User})
     * @return 200 with the updated CR
     */
    @PostMapping("/{crId}/appendix/generate")
    public ResponseEntity<ApiResponse<ChangeRequestDetail>> generateAppendix(@PathVariable UUID crId,
                                                                            Authentication authentication) {
        log.info("generateAppendix - start: cr={}", crId);
        appendixService.generate(crId, callerId(authentication));
        ChangeRequestDetail detail = changeRequestService.getDetail(crId);
        log.info("generateAppendix - end: cr={}", crId);
        return ResponseEntity.ok(ApiResponse.success(detail, "Change request appendix generated"));
    }

    /**
     * Records that Orivo verified the owner's identity for the CR appendix, before the owner signs (US-117): step
     * {@code CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION} -> {@code CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN},
     * the owner is notified in-app. A second call returns 200 with the first record kept.
     *
     * @param crId           the CR ID
     * @param request        method, note and the appendix revision on screen
     * @param authentication the current authentication (principal is the verifying admin {@link User})
     * @return 200 with the CR ({@code identityVerifiedAt} set)
     */
    @PostMapping("/{crId}/appendix/identity-verification")
    public ResponseEntity<ApiResponse<ChangeRequestDetail>> verifyIdentity(@PathVariable UUID crId,
                                                                          @RequestBody IdentityVerificationRequest request,
                                                                          Authentication authentication) {
        log.info("verifyIdentity - start: cr={}", crId);
        boolean recorded = signingService.verifyIdentity(crId, callerId(authentication), request);
        ChangeRequestDetail detail = changeRequestService.getDetail(crId);
        log.info("verifyIdentity - end: cr={}", crId);
        return ResponseEntity.ok(ApiResponse.success(detail,
                recorded ? "Identity verified" : "Identity already verified"));
    }

    /**
     * Signs the CR appendix for Orivo (US-30): allowed at {@code CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN} (or, for an
     * appendix signed before US-117, at {@code CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION} once verified, else
     * 400 {@code IDENTITY_NOT_VERIFIED}); the CR moves to
     * step {@code BUILD} (US-67; project unchanged) and, when the deposit is > 0, one deposit
     * invoice is issued ({@code depositInvoice} in the response).
     *
     * @param crId           the CR ID
     * @param request        the Orivo signature image (base64 PNG)
     * @param authentication the current authentication (principal is the signing admin {@link User})
     * @return 200 with the signed CR
     */
    @PostMapping("/{crId}/appendix/orivo-sign")
    public ResponseEntity<ApiResponse<ChangeRequestDetail>> orivoSign(@PathVariable UUID crId,
                                                                   @RequestBody(required = false) OrivoSignRequest request,
                                                                   Authentication authentication) {
        log.info("orivoSign - start: cr={}", crId);
        signingService.orivoSign(crId, callerId(authentication), request);
        ChangeRequestDetail detail = changeRequestService.getDetail(crId);
        log.info("orivoSign - end: cr={}", crId);
        return ResponseEntity.ok(ApiResponse.success(detail, "Change request appendix signed by Orivo"));
    }

    /**
     * Moves a CR from step {@code BUILD} to {@code HANDOVER} (US-65); the owner is notified in-app.
     *
     * @param crId           the CR ID
     * @param authentication the current authentication (principal is the acting admin {@link User})
     * @return 200 with the updated CR
     */
    @PostMapping("/{crId}/advance")
    public ResponseEntity<ApiResponse<ChangeRequestDetail>> advance(@PathVariable UUID crId,
                                                                   Authentication authentication) {
        log.info("advance - start: cr={}", crId);
        lifecycleService.advance(crId, callerId(authentication));
        ChangeRequestDetail detail = changeRequestService.getDetail(crId);
        log.info("advance - end: cr={}", crId);
        return ResponseEntity.ok(ApiResponse.success(detail, "Change request moved to handover"));
    }

    /**
     * Marks a CR at step {@code HANDOVER} completed (US-65): status {@code COMPLETED}; when price - deposit > 0 one
     * balance invoice is issued ({@code balanceInvoice} in the response).
     *
     * @param crId           the CR ID
     * @param authentication the current authentication (principal is the acting admin {@link User})
     * @return 200 with the completed CR
     */
    @PostMapping("/{crId}/complete")
    public ResponseEntity<ApiResponse<ChangeRequestDetail>> complete(@PathVariable UUID crId,
                                                                    Authentication authentication) {
        log.info("complete - start: cr={}", crId);
        lifecycleService.complete(crId, callerId(authentication));
        ChangeRequestDetail detail = changeRequestService.getDetail(crId);
        log.info("complete - end: cr={}", crId);
        return ResponseEntity.ok(ApiResponse.success(detail, "Change request completed"));
    }

    /**
     * Cancels a CR at step {@code BUILD} or {@code HANDOVER} (US-65) with a required reason (trimmed, <= 1000);
     * existing invoices are kept.
     *
     * @param crId           the CR ID
     * @param request        the cancel reason
     * @param authentication the current authentication (principal is the acting admin {@link User})
     * @return 200 with the cancelled CR
     */
    @PostMapping("/{crId}/cancel")
    public ResponseEntity<ApiResponse<ChangeRequestDetail>> cancel(@PathVariable UUID crId,
                                                                  @Valid @RequestBody CancelChangeRequestRequest request,
                                                                  Authentication authentication) {
        log.info("cancel - start: cr={}", crId);
        lifecycleService.cancel(crId, callerId(authentication), request.getReason());
        ChangeRequestDetail detail = changeRequestService.getDetail(crId);
        log.info("cancel - end: cr={}", crId);
        return ResponseEntity.ok(ApiResponse.success(detail, "Change request cancelled"));
    }

    private static UUID callerId(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof User caller)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        return caller.getId();
    }
}
