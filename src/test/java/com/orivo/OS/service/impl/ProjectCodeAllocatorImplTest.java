package com.orivo.OS.service.impl;

import com.orivo.OS.repository.ProjectCodeCounterRepository;
import com.orivo.OS.service.ProjectCodeAllocator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link ProjectCodeAllocatorImpl} and {@link ProjectCodeAllocator#format} (BUG-060).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ProjectCodeAllocatorImplTest {

    @Mock
    private ProjectCodeCounterRepository repository;

    private ProjectCodeAllocatorImpl allocatorAt(String utcInstant) {
        // UTC clock on purpose: the allocator itself must take the year in Vietnam time
        Clock clock = Clock.fixed(Instant.parse(utcInstant), ZoneOffset.UTC);
        return new ProjectCodeAllocatorImpl(repository, clock);
    }

    @ParameterizedTest
    @CsvSource({
            "1, ORV-2026-0001",
            "42, ORV-2026-0042",
            "9999, ORV-2026-9999",
            "10000, ORV-2026-10000"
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

        assertThat(allocatorAt(instant).next()).isEqualTo("ORV-" + year + "-0001");

        verify(repository).next(year);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void next_yearRollover_usesNewYearCounter() {
        when(repository.next(2026)).thenReturn(57);
        when(repository.next(2027)).thenReturn(1);

        assertThat(allocatorAt("2026-12-31T16:59:59Z").next()).isEqualTo("ORV-2026-0057");
        assertThat(allocatorAt("2026-12-31T17:00:00Z").next()).isEqualTo("ORV-2027-0001");
    }

    @Test
    void next_propagatesRepositoryFailure() {
        RuntimeException failure = new IllegalStateException("db down");
        when(repository.next(2026)).thenThrow(failure);

        assertThatThrownBy(() -> allocatorAt("2026-06-15T03:00:00Z").next()).isSameAs(failure);
    }

    @Test
    void next_requiresCallerTransaction() throws NoSuchMethodException {
        Transactional tx = ProjectCodeAllocatorImpl.class.getMethod("next").getAnnotation(Transactional.class);

        assertThat(tx).isNotNull();
        assertThat(tx.propagation()).isEqualTo(Propagation.MANDATORY);
    }

    @Test
    void format_padsToFourDigits() {
        assertThat(ProjectCodeAllocator.format(2026, 7)).isEqualTo("ORV-2026-0007");
        assertThat(ProjectCodeAllocator.format(2030, 12345)).isEqualTo("ORV-2030-12345");
    }
}
