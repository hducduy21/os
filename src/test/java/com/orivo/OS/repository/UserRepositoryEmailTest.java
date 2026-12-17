package com.orivo.OS.repository;

import com.orivo.OS.entity.User;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for the case-insensitive default methods of {@link UserRepository} (BUG-063); the abstract
 * queries are stubbed, the default methods run for real.
 *
 * @author Claude Code
 */
class UserRepositoryEmailTest {

    private final UserRepository repository = mock(UserRepository.class, CALLS_REAL_METHODS);

    @Test
    void findByEmail_null_returnsEmptyWithoutQuery() {
        assertThat(repository.findByEmail(null)).isEmpty();

        verify(repository, never()).findAllByEmailIgnoreCase(any(), any());
    }

    @Test
    void findByEmail_passesNormalizedAndTrimmedRaw_returnsFirstMatch() {
        User exact = User.builder().email("Alice@Example.com").build();
        User other = User.builder().email("alice@example.com").build();
        doReturn(List.of(exact, other)).when(repository)
                .findAllByEmailIgnoreCase("alice@example.com", "Alice@Example.com");

        Optional<User> result = repository.findByEmail("  Alice@Example.com ");

        assertThat(result).containsSame(exact);
        verify(repository).findAllByEmailIgnoreCase("alice@example.com", "Alice@Example.com");
    }

    @Test
    void findByEmail_noMatch_returnsEmpty() {
        doReturn(List.of()).when(repository).findAllByEmailIgnoreCase(anyString(), anyString());

        assertThat(repository.findByEmail("ghost@example.com")).isEmpty();
    }

    @Test
    void existsByEmail_null_returnsFalseWithoutQuery() {
        assertThat(repository.existsByEmail(null)).isFalse();

        verify(repository, never()).existsByNormalizedEmail(any());
    }

    @Test
    void existsByEmail_queriesNormalizedEmail() {
        doReturn(true).when(repository).existsByNormalizedEmail("bob@example.com");

        assertThat(repository.existsByEmail(" BOB@Example.com")).isTrue();
        verify(repository).existsByNormalizedEmail("bob@example.com");
    }

    @Test
    void existsByEmail_noMatch_returnsFalse() {
        doReturn(false).when(repository).existsByNormalizedEmail("bob@example.com");

        assertThat(repository.existsByEmail("bob@example.com")).isFalse();
    }
}
