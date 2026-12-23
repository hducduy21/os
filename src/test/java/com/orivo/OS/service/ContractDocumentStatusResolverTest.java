package com.orivo.OS.service;

import com.orivo.OS.entity.enums.ContractDocumentStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Decision table of {@link ContractDocumentStatusResolver} (US-61, SD-epic-6 §4.2).
 *
 * @author Claude Code
 */
class ContractDocumentStatusResolverTest {

    private static final String SIGN = "CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN";
    private static final String VERIFY = "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION";

    @ParameterizedTest(name = "closed={0} step={1} customer={2} identity={3} orivo={4} -> {5}")
    @CsvSource({
            "false," + SIGN + ",false,false,false,AWAITING_CUSTOMER_SIGNATURE",
            "false," + SIGN + ",false,true,false,AWAITING_CUSTOMER_SIGNATURE",
            "false," + VERIFY + ",false,false,false,AWAITING_IDENTITY_VERIFICATION",
            "false,CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN,true,true,false,AWAITING_ORIVO_SIGNATURE",
            // signed in the order used before US-116
            "false," + VERIFY + ",true,false,false,AWAITING_IDENTITY_VERIFICATION",
            "false," + VERIFY + ",true,true,false,AWAITING_ORIVO_SIGNATURE",
            "false,BUILD,true,true,true,FULLY_SIGNED",
            "true," + SIGN + ",false,false,false,CANCELLED",
            "true," + VERIFY + ",false,false,false,CANCELLED",
            "true,CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN,true,true,false,CANCELLED",
            "true,BUILD,true,true,true,FULLY_SIGNED"
    })
    void resolve(boolean closed, ProjectStep step, boolean customer, boolean identity, boolean orivo,
                 ContractDocumentStatus expected) {
        LocalDateTime at = LocalDateTime.of(2026, 12, 1, 0, 0);

        assertThat(ContractDocumentStatusResolver.resolve(closed, step, customer ? at : null, identity ? at : null,
                orivo ? at : null)).isEqualTo(expected);
    }
}
