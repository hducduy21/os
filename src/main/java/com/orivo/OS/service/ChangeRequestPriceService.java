package com.orivo.OS.service;

import com.orivo.OS.dto.request.ChangeRequestPriceDecisionRequest;
import com.orivo.OS.dto.request.SetChangeRequestPriceRequest;

import java.util.UUID;

/**
 * Change Request price and deposit (US-26, SD-epic-4-change-request §3, §3.1, §3.2). Each action runs in one
 * transaction (default propagation) behind {@link ChangeRequestGuard}. The project (price, paid, stage, step,
 * invoices) is never changed and no invoice is created here.
 *
 * @author Claude Code
 */
public interface ChangeRequestPriceService {

    /**
     * Sends or re-sends the CR price and deposit (ADMIN). Order: guard ({@code CHANGE_REQUEST_NOT_FOUND},
     * {@code PROJECT_CANCELLED}, {@code CHANGE_REQUEST_CLOSED}) -> price-locked step -> {@code PRICE_ALREADY_CONFIRMED}
     * -> step not ESTIMATING/WAITING_CONFIRMATION/RE_ESTIMATE -> {@code INVALID_STEP} -> {@link ChangeRequestPriceRules}
     * -> store (HALF_UP scale 2), {@code price_sent_at} on the first send, step {@code CONFIRM_PRICE_WAITING_CONFIRMATION},
     * activity "CR-0n price sent", in-app {@code CR_PRICE_ESTIMATED} to the owner. An unchanged re-send while
     * already waiting produces no activity and no notification.
     *
     * @param crId    the CR id
     * @param adminId the acting admin
     * @param request the price and deposit
     * @throws com.orivo.OS.exception.AppException on any broken rule; nothing is changed then
     */
    void setPrice(UUID crId, UUID adminId, SetChangeRequestPriceRequest request);

    /**
     * Records the owner's decision on the CR price (owner). Order: status unknown ->
     * {@code INVALID_PRICE_CONFIRMATION_STATUS} (nothing loaded); price/deposit missing -> {@code VALIDATION_ERROR};
     * guard ({@code CHANGE_REQUEST_NOT_FOUND}, {@code FORBIDDEN_ACCESS}, {@code PROJECT_CANCELLED},
     * {@code CHANGE_REQUEST_CLOSED}) -> step not {@code CONFIRM_PRICE_WAITING_CONFIRMATION} ->
     * {@code PRICE_NOT_AWAITING_CONFIRMATION} -> echoed price or deposit differs from the stored terms -> 409
     * {@code PRICE_CHANGED} with the current terms (nothing written). {@code CONFIRMED}: {@code price_confirmed_at},
     * {@code PRICE_CONFIRMED} -> {@code CONTRACT_GENERATING} in the same transaction, activity "CR-0n price
     * confirmed", {@code AppendixGenerationRequestedEvent} published (no invoice). {@code RE_ESTIMATE}:
     * {@code CONFIRM_PRICE_RE_ESTIMATE}, activity "CR-0n re-estimate requested".
     *
     * @param crId    the CR id
     * @param ownerId the calling customer
     * @param request the decision with the viewed price and deposit
     * @throws com.orivo.OS.exception.AppException on any broken rule; nothing is changed then
     * @throws com.orivo.OS.exception.PriceChangedException when the terms changed since the owner viewed them
     */
    void decide(UUID crId, UUID ownerId, ChangeRequestPriceDecisionRequest request);
}
