package com.orivo.OS.entity;

import com.orivo.OS.entity.enums.NotificationAudience;
import com.orivo.OS.entity.enums.NotificationCategory;
import com.orivo.OS.entity.enums.NotificationKind;
import com.orivo.OS.entity.enums.NotificationLinkTarget;
import com.orivo.OS.entity.enums.NotificationType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Pins the {@link NotificationType} metadata to the SD-epic-5 §3 event catalogue (US-45).
 *
 * @author Claude Code
 */
class NotificationTypeMetadataTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "PRICE_ESTIMATED;OWNER;STAGE_CHANGES;GENERAL;CUSTOMER_PROJECT;amount,currency,developmentDays,revision",
            "POINT_RATE_PROPOSED;OWNER;STAGE_CHANGES;GENERAL;CUSTOMER_PROJECT;amount,currency,revision",
            "ADMIN_POINT_RATE_CONFIRMED;ADMINS;STAGE_CHANGES;GENERAL;ADMIN_PROJECT;amount,currency",
            "ADMIN_POINT_RATE_RE_ESTIMATE_REQUESTED;ADMINS;STAGE_CHANGES;GENERAL;ADMIN_PROJECT;amount,currency",
            "CONTRACT_READY;OWNER;STAGE_CHANGES;GENERAL;CUSTOMER_PROJECT;contractNumber",
            "SIGNING_PROCESS_CHANGED;OWNER;STAGE_CHANGES;GENERAL;CUSTOMER_PROJECT;contractNumber,crCode,changeRequestId",
            "CONTRACT_SIGNED;OWNER;STAGE_CHANGES;BUILD;CUSTOMER_PROJECT;contractNumber",
            "STAGE_ADVANCED;OWNER;STAGE_CHANGES;BUILD;CUSTOMER_PROJECT;stage",
            "PROJECT_STATUS_CHANGED;OWNER;STAGE_CHANGES;GENERAL;CUSTOMER_PROJECT;status,reason",
            "INVOICE_CREATED;OWNER;PAYMENT_RECEIPTS;PAYMENT;CUSTOMER_PAYMENTS;invoiceNumber,invoiceKind,amount,currency,dueDate",
            "PAYMENT_RECEIVED;OWNER;PAYMENT_RECEIPTS;PAYMENT;CUSTOMER_PAYMENTS;invoiceNumber,amount,currency",
            "INVOICE_DUE_SOON;OWNER;PAYMENT_RECEIPTS;PAYMENT;CUSTOMER_PAYMENTS;invoiceNumber,amount,currency,dueDate,daysLeft",
            "INVOICE_OVERDUE;OWNER;PAYMENT_RECEIPTS;PAYMENT;CUSTOMER_PAYMENTS;invoiceNumber,amount,currency,dueDate,daysOverdue",
            "TRANSFER_NOT_RECEIVED;OWNER;PAYMENT_RECEIPTS;PAYMENT;CUSTOMER_PAYMENTS;invoiceNumber,amount,currency,reason",
            "INVOICE_VOIDED;OWNER;PAYMENT_RECEIPTS;PAYMENT;CUSTOMER_PAYMENTS;invoiceNumber,amount,currency,reason",
            "ADMIN_TRANSFER_REPORTED;ADMINS;PAYMENT_RECEIPTS;PAYMENT;ADMIN_PAYMENTS;customerName,projectName,invoiceNumber,amount,currency,paymentAmount,paymentCurrency",
            "ADMIN_PROJECT_CREATED;ADMINS;STAGE_CHANGES;GENERAL;ADMIN_PROJECT;''",
            "ADMIN_PRICE_CONFIRMED;ADMINS;STAGE_CHANGES;GENERAL;ADMIN_PROJECT;amount,currency",
            "ADMIN_RE_ESTIMATE_REQUESTED;ADMINS;STAGE_CHANGES;GENERAL;ADMIN_PROJECT;amount,currency",
            "ADMIN_IDENTITY_VERIFICATION_REQUIRED;ADMINS;STAGE_CHANGES;GENERAL;ADMIN_PROJECT;contractNumber",
            "IDENTITY_VERIFIED;OWNER;STAGE_CHANGES;GENERAL;CUSTOMER_PROJECT;contractNumber",
            "ADMIN_CUSTOMER_SIGNED;ADMINS;STAGE_CHANGES;GENERAL;ADMIN_PROJECT;contractNumber",
            "ADMIN_PAYMENT_RECEIVED;ADMINS;PAYMENT_RECEIPTS;PAYMENT;ADMIN_PAYMENTS;invoiceNumber,amount,currency",
            "ADMIN_PAYMENT_AFTER_CANCEL;ADMINS;PAYMENT_RECEIPTS;PAYMENT;ADMIN_PAYMENTS;invoiceNumber,amount,currency",
            "ADMIN_CR_CREATED;ADMINS;STAGE_CHANGES;GENERAL;ADMIN_CHANGE_REQUEST;crCode,changeRequestId",
            "CR_REJECTED;OWNER;STAGE_CHANGES;GENERAL;CUSTOMER_CHANGE_REQUEST;crCode,changeRequestId",
            "CR_PRICE_ESTIMATED;OWNER;STAGE_CHANGES;GENERAL;CUSTOMER_CHANGE_REQUEST;crCode,changeRequestId,amount,deposit,currency,revision",
            "CR_APPENDIX_READY;OWNER;STAGE_CHANGES;GENERAL;CUSTOMER_CHANGE_REQUEST;crCode,changeRequestId",
            "ADMIN_CR_VERIFICATION_REQUIRED;ADMINS;STAGE_CHANGES;GENERAL;ADMIN_CHANGE_REQUEST;crCode,changeRequestId",
            "CR_IDENTITY_VERIFIED;OWNER;STAGE_CHANGES;GENERAL;CUSTOMER_CHANGE_REQUEST;crCode,changeRequestId",
            "ADMIN_CR_CUSTOMER_SIGNED;ADMINS;STAGE_CHANGES;GENERAL;ADMIN_CHANGE_REQUEST;crCode,changeRequestId",
            "CR_HANDOVER;OWNER;STAGE_CHANGES;GENERAL;CUSTOMER_CHANGE_REQUEST;crCode,changeRequestId",
            "CR_COMPLETED;OWNER;STAGE_CHANGES;GENERAL;CUSTOMER_CHANGE_REQUEST;crCode,changeRequestId",
            "CR_CANCELLED;OWNER;STAGE_CHANGES;GENERAL;CUSTOMER_CHANGE_REQUEST;crCode,changeRequestId"
    })
    void metadataMatchesCatalogue(NotificationType type, NotificationAudience audience,
                                  NotificationCategory category, NotificationKind kind,
                                  NotificationLinkTarget linkTarget, String paramKeys) {
        assertThat(type.audience()).isEqualTo(audience);
        assertThat(type.category()).isEqualTo(category);
        assertThat(type.kind()).isEqualTo(kind);
        assertThat(type.linkTarget()).isEqualTo(linkTarget);
        assertThat(type.paramKeys()).containsExactlyElementsOf(
                paramKeys.isEmpty() ? List.of() : Arrays.asList(paramKeys.split(",")));
        assertThat(type.isAdminType()).isEqualTo(audience == NotificationAudience.ADMINS);
        assertThat(type.isAdminType()).isEqualTo(type.name().startsWith("ADMIN_"));
    }

    @Test
    void catalogueHasNoExtraTypesAndNamesFitTheColumn() {
        assertThat(NotificationType.values()).hasSize(36);
        assertThat(NotificationType.values()).allSatisfy(t -> assertThat(t.name().length()).isLessThanOrEqualTo(60));
    }

    @Test
    void onlyChangeRequestAndLeadTypesAreInAppOnly() {
        assertThat(Arrays.stream(NotificationType.values()).filter(t -> !t.emailEnabled()))
                .containsExactly(NotificationType.ADMIN_CR_CREATED, NotificationType.CR_REJECTED,
                        NotificationType.CR_PRICE_ESTIMATED, NotificationType.CR_APPENDIX_READY,
                        NotificationType.ADMIN_CR_VERIFICATION_REQUIRED, NotificationType.CR_IDENTITY_VERIFIED,
                        NotificationType.ADMIN_CR_CUSTOMER_SIGNED, NotificationType.CR_HANDOVER,
                        NotificationType.CR_COMPLETED, NotificationType.CR_CANCELLED,
                        NotificationType.ADMIN_LEAD_CREATED, NotificationType.ADMIN_LEAD_CLAIMED);
    }

    @Test
    void paramKeysAreImmutable() {
        assertThatThrownBy(() -> NotificationType.CONTRACT_READY.paramKeys().add("x"))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
