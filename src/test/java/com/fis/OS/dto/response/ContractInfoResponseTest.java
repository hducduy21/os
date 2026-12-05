package com.fis.OS.dto.response;

import com.fis.OS.entity.Contract;
import com.fis.OS.entity.SignerInfo;
import com.fis.OS.entity.enums.ProjectContractType;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link ContractInfoResponse#from(Contract)}.
 *
 * @author Claude Code
 */
class ContractInfoResponseTest {

    @Test
    void from_null_returnsNull() {
        assertThat(ContractInfoResponse.from(null)).isNull();
    }

    @Test
    void from_record_mapsAllFieldsAndLeavesSignerNull() {
        LocalDate signDate = LocalDate.of(2026, 12, 5);
        LocalDateTime generatedAt = LocalDateTime.of(2026, 12, 5, 10, 0);
        LocalDateTime submittedAt = generatedAt.plusDays(1);
        Contract contract = Contract.builder()
                .contractNumber("FP-2026-0001")
                .contractType(ProjectContractType.FIXED_PRICE)
                .fileKey("project/x/contract/contract.pdf")
                .signDate(signDate)
                .signPlace("Ha Noi")
                .generatedAt(generatedAt)
                .signerInfoSubmittedAt(submittedAt)
                .signerInfo(SignerInfo.builder().name("A").build())
                .build();

        ContractInfoResponse response = ContractInfoResponse.from(contract);

        assertThat(response.getNumber()).isEqualTo("FP-2026-0001");
        assertThat(response.getType()).isEqualTo(ProjectContractType.FIXED_PRICE);
        assertThat(response.getSignDate()).isEqualTo(signDate);
        assertThat(response.getSignPlace()).isEqualTo("Ha Noi");
        assertThat(response.getGeneratedAt()).isEqualTo(generatedAt);
        assertThat(response.getSignerInfoSubmittedAt()).isEqualTo(submittedAt);
        assertThat(response.getSigner()).isNull();
    }
}
