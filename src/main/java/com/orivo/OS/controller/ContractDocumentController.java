package com.orivo.OS.controller;

import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.dto.response.ContractDocumentResponse;
import com.orivo.OS.service.ContractDocumentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Contract documents of a project for the Contract tab (US-61, SD-epic-6 §4.1). Owner or ADMIN
 * ({@code canAccessProject}: customer non-owner / unknown project 403, admin unknown project 404, anonymous 401).
 *
 * @author Claude Code
 */
@RestController
@RequiredArgsConstructor
@Slf4j
public class ContractDocumentController {

    private final ContractDocumentService contractDocumentService;

    /**
     * Lists the main contract first, then the generated CR appendices by CR number, each with its signing status.
     *
     * @param id the project ID
     * @return 200 with the documents (empty array when none)
     */
    @GetMapping("/api/projects/{id}/contract-documents")
    @PreAuthorize("@resourceAccess.canAccessProject(#id, authentication)")
    public ResponseEntity<ApiResponse<List<ContractDocumentResponse>>> list(@PathVariable UUID id) {
        log.info("list - start: project={}", id);
        List<ContractDocumentResponse> documents = contractDocumentService.list(id);
        log.info("list - end: project={}", id);
        return ResponseEntity.ok(ApiResponse.success(documents, "Contract documents retrieved"));
    }
}
