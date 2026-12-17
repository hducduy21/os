package com.orivo.OS.dto.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * Body of the Orivo (admin) contract signature (US-23, {@code POST /api/admin/projects/{id}/contract/orivo-sign},
 * SD-epic-3 §22.3). Rules are applied by {@link com.orivo.OS.service.SignatureImageValidator}. The image is never part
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
public class OrivoSignRequest {
    /** Base64 PNG, optionally as a {@code data:image/png;base64,} URL; at most 200 KB decoded. */
    private String signatureImage;
}
