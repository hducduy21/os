package com.fis.OS.dto.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * Body of the FIS (admin) contract signature (US-23, {@code POST /api/admin/projects/{id}/contract/fis-sign},
 * SD-epic-3 §22.3). Rules are applied by {@link com.fis.OS.service.SignatureImageValidator}. The image is never part
 * of {@code toString}.
 *
 * @author Claude Code
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString(exclude = "signatureImage")
public class FisSignRequest {
    /** Base64 PNG, optionally as a {@code data:image/png;base64,} URL; at most 200 KB decoded. */
    private String signatureImage;
}
