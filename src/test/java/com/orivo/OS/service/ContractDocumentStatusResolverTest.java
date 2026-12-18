package com.orivo.OS.service;

import com.orivo.OS.entity.enums.ContractDocumentStatus;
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

    @ParameterizedTest(name = "closed={0} customer={1} identity={2} orivo={3} -> {4}")
    @CsvSource({
            "false,false,false,false,AWAITING_CUSTOMER_SIGNATURE",
            "false,false,true,false,AWAITING_CUSTOMER_SIGNATURE",
            "false,true,false,false,AWAITING_IDENTITY_VERIFICATION",
            "false,true,true,false,AWAITING_ORIVO_SIGNATURE",
            "false,true,true,true,FULLY_SIGNED",
            "true,false,false,false,CANCELLED",
            "true,true,false,false,CANCELLED",
            "true,true,true,false,CANCELLED",
            "true,true,true,true,FULLY_SIGNED"
    })
    void resolve(boolean closed, boolean customer, boolean identity, boolean orivo, ContractDocumentStatus expected) {
        LocalDateTime at = LocalDateTime.of(2026, 12, 1, 0, 0);

        assertThat(ContractDocumentStatusResolver.resolve(closed, customer ? at : null, identity ? at : null,
                orivo ? at : null)).isEqualTo(expected);
    }
}
