package com.orivo.OS.service.impl;

import com.orivo.OS.service.AppTime;
import com.orivo.OS.repository.InvoiceNumberCounterRepository;
import com.orivo.OS.service.InvoiceNumberAllocator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/**
 * Counter-backed {@link InvoiceNumberAllocator}: the year comes from the injected {@link Clock}
 * (Asia/Ho_Chi_Minh), the sequence from the atomic per-year counter row.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InvoiceNumberAllocatorImpl implements InvoiceNumberAllocator {

    private final InvoiceNumberCounterRepository invoiceNumberCounterRepository;
    private final Clock clock;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public String next() {
        log.info("next - start");
        int year = AppTime.businessToday(clock).getYear();
        int seq = invoiceNumberCounterRepository.next(year);
        String number = InvoiceNumberAllocator.format(year, seq);
        log.info("next - end: {}", number);
        return number;
    }
}
