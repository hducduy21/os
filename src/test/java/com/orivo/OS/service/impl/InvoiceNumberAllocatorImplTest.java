package com.orivo.OS.service.impl;

import com.orivo.OS.repository.InvoiceNumberCounterRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link InvoiceNumberAllocatorImpl} (BUG-020).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class InvoiceNumberAllocatorImplTest {

    @Mock
    private InvoiceNumberCounterRepository repository;

    private InvoiceNumberAllocatorImpl allocatorAt(String utcInstant) {
        // UTC clock on purpose: the allocator itself must take the year in Vietnam time
        Clock clock = Clock.fixed(Instant.parse(utcInstant), ZoneOffset.UTC);
        return new InvoiceNumberAllocatorImpl(repository, clock);
    }

    @ParameterizedTest
    @CsvSource({
            "1, INV-2026-0001",
            "42, INV-2026-0042",
            "9999, INV-2026-9999",
            "10000, INV-2026-10000"
    })
    void next_formatsSequencePaddedToAtLeastFourDigits(int seq, String expected) {
        when(repository.next(2026)).thenReturn(seq);

        assertThat(allocatorAt("2026-06-15T03:00:00Z").next()).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
            // 31/12/2026 23:59:59 in Vietnam
            "2026-12-31T16:59:59Z, 2026",
            // 01/01/2027 00:00 in Vietnam, still 2026 in UTC
            "2026-12-31T17:00:00Z, 2027",
            "2026-12-31T17:30:00Z, 2027"
    })
    void next_takesYearFromClockInVietnamTime(String instant, int year) {
        when(repository.next(year)).thenReturn(1);

        assertThat(allocatorAt(instant).next()).isEqualTo("INV-" + year + "-0001");

        verify(repository).next(year);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void next_propagatesRepositoryFailure() {
        RuntimeException failure = new IllegalStateException("db down");
        when(repository.next(2026)).thenThrow(failure);

        assertThatThrownBy(() -> allocatorAt("2026-06-15T03:00:00Z").next()).isSameAs(failure);
    }
}
