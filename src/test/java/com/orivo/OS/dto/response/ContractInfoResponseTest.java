package com.orivo.OS.dto.response;

import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.entity.enums.SignerIdType;
import org.junit.jupiter.api.Test;

import java.time.Instant;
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
    void from_record_mapsAllFields() {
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
                .signerInfo(SignerInfo.builder().name("A").idType(SignerIdType.PASSPORT).idNumber("B1234567")
                        .phone("0901 234 567").email("a@example.com").address("Ha Noi").build())
                .build();

        ContractInfoResponse response = ContractInfoResponse.from(contract);

        assertThat(response.getNumber()).isEqualTo("FP-2026-0001");
        assertThat(response.getType()).isEqualTo(ProjectContractType.FIXED_PRICE);
        assertThat(response.getSignDate()).isEqualTo(signDate);
        assertThat(response.getSignPlace()).isEqualTo("Ha Noi");
        assertThat(response.getGeneratedAt()).isEqualTo(Instant.parse("2026-12-05T10:00:00Z"));
        assertThat(response.getSignerInfoSubmittedAt()).isEqualTo(Instant.parse("2026-12-06T10:00:00Z"));
        assertThat(response.getSigner()).usingRecursiveComparison().isEqualTo(ContractSignerResponse.builder()
                .name("A").idType("PASSPORT").idTitle("Passport number").idNumber("B1234567")
                .phone("0901 234 567").email("a@example.com").address("Ha Noi").build());
    }

    @Test
    void from_recordWithoutSnapshot_leavesSignerNull() {
        assertThat(ContractInfoResponse.from(Contract.builder().build()).getSigner()).isNull();
    }

    @Test
    void from_snapshotWithoutIdType_leavesTypeAndTitleNull() {
        Contract contract = Contract.builder().signerInfo(SignerInfo.builder().name("A").build()).build();

        ContractSignerResponse signer = ContractInfoResponse.from(contract).getSigner();

        assertThat(signer.getName()).isEqualTo("A");
        assertThat(signer.getIdType()).isNull();
        assertThat(signer.getIdTitle()).isNull();
    }
}
