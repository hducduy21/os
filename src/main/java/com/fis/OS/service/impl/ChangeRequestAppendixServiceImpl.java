package com.fis.OS.service.impl;

import com.fis.OS.entity.ChangeRequest;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.ChangeRequestRepository;
import com.fis.OS.service.ChangeRequestAppendixService;
import com.fis.OS.service.ChangeRequestAppendixTx;
import com.fis.OS.service.ChangeRequestMapper;
import com.fis.OS.service.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Default {@link ChangeRequestAppendixService}. {@link #generate} has no transaction and loads nothing itself, so
 * the request's open-in-view persistence context never caches a pre-generation copy of the CR (the admin retry
 * re-reads the detail afterwards); everything runs in {@link ChangeRequestAppendixTx} ({@code REQUIRES_NEW}).
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChangeRequestAppendixServiceImpl implements ChangeRequestAppendixService {

    private final ChangeRequestAppendixTx appendixTx;
    private final ChangeRequestRepository changeRequestRepository;
    private final StorageService storageService;

    /**
     * {@inheritDoc}
     */
    @Override
    public void generate(UUID crId, UUID actorId) {
        log.info("generate - start: cr={}", crId);
        appendixTx.generateLocked(crId, actorId);
        log.info("generate - end: cr={}", crId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public AppendixFile getPdf(UUID crId) {
        log.info("getPdf - start: cr={}", crId);
        ChangeRequest cr = changeRequestRepository.findById(crId)
                .orElseThrow(() -> new AppException(ErrorCode.CHANGE_REQUEST_NOT_FOUND));
        String key = cr.getAppendixFileKey();
        if (key == null || key.isBlank()) {
            log.warn("getPdf - no appendix generated for cr={}", crId);
            throw new AppException(ErrorCode.APPENDIX_NOT_FOUND);
        }
        StorageService.StoredObject object;
        try {
            object = storageService.getObject(key);
        } catch (AppException e) {
            if (e.getErrorCode() == ErrorCode.STORAGE_OBJECT_NOT_FOUND) {
                log.warn("getPdf - appendix object missing in storage for cr={}", crId);
                throw new AppException(ErrorCode.APPENDIX_NOT_FOUND, e);
            }
            throw e;
        }
        String projectCode = cr.getProject() != null ? cr.getProject().getCode() : null;
        String fileName = (projectCode != null ? projectCode + "-" : "") + ChangeRequestMapper.code(cr.getSeq())
                + "-appendix.pdf";
        log.info("getPdf - end: cr={}", crId);
        return new AppendixFile(object.content(), fileName);
    }
}
