package com.fis.OS.service.impl;

import com.fis.OS.repository.ProjectCodeCounterRepository;
import com.fis.OS.service.ProjectCodeAllocator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Year;

/**
 * Counter-backed {@link ProjectCodeAllocator}: the year comes from the injected {@link Clock}
 * (Asia/Ho_Chi_Minh), the sequence from the atomic per-year counter row (BUG-060).
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectCodeAllocatorImpl implements ProjectCodeAllocator {

    private final ProjectCodeCounterRepository projectCodeCounterRepository;
    private final Clock clock;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public String next() {
        log.info("next - start");
        int year = Year.now(clock).getValue();
        int seq = projectCodeCounterRepository.next(year);
        String code = ProjectCodeAllocator.format(year, seq);
        log.info("next - end: {}", code);
        return code;
    }
}
