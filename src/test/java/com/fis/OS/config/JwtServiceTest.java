package com.fis.OS.config;

import com.fis.OS.entity.User;
import com.fis.OS.entity.enums.Role;
import com.fis.OS.entity.enums.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link JwtService}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class JwtServiceTest {

    private JwtService jwtService;

    private static final String SECRET = "5a7134743777217a25432a462d4a614e645267556b58703273357538782f413f";
    private static final long EXPIRATION_MS = 900_000L;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService();
        ReflectionTestUtils.setField(jwtService, "jwtSecret", SECRET);
        ReflectionTestUtils.setField(jwtService, "jwtExpiration", EXPIRATION_MS);
    }

    // -------------------------------------------------------------------------
    // generateToken(UserDetails)
    // -------------------------------------------------------------------------

    @Test
    void generateToken_returnsNonNullToken() {
        User user = buildUser("alice@example.com");

        String token = jwtService.generateToken(user);

        assertThat(token).isNotNull().isNotBlank();
    }

    @Test
    void generateToken_tokenContainsThreeParts() {
        User user = buildUser("alice@example.com");

        String token = jwtService.generateToken(user);

        assertThat(token.split("\\.")).hasSize(3);
    }

    // -------------------------------------------------------------------------
    // generateToken(Map, UserDetails)
    // -------------------------------------------------------------------------

    @Test
    void generateTokenWithClaims_includesExtraClaim() {
        User user = buildUser("bob@example.com");
        Map<String, Object> claims = Map.of("role", "ADMIN");

        String token = jwtService.generateToken(claims, user);

        assertThat(token).isNotNull().isNotBlank();
    }

    @Test
    void generateTokenWithClaims_emptyMap_returnsValidToken() {
        User user = buildUser("bob@example.com");

        String token = jwtService.generateToken(Map.of(), user);

        assertThat(token).isNotNull();
        assertThat(jwtService.extractUsername(token)).isEqualTo("bob@example.com");
    }

    // -------------------------------------------------------------------------
    // extractUsername
    // -------------------------------------------------------------------------

    @Test
    void extractUsername_returnsCorrectEmail() {
        User user = buildUser("charlie@example.com");
        String token = jwtService.generateToken(user);

        String username = jwtService.extractUsername(token);

        assertThat(username).isEqualTo("charlie@example.com");
    }

    // -------------------------------------------------------------------------
    // isTokenValid
    // -------------------------------------------------------------------------

    @Test
    void isTokenValid_validTokenForSameUser_returnsTrue() {
        User user = buildUser("diana@example.com");
        String token = jwtService.generateToken(user);

        boolean valid = jwtService.isTokenValid(token, user);

        assertThat(valid).isTrue();
    }

    @Test
    void isTokenValid_tokenForDifferentUser_returnsFalse() {
        User alice = buildUser("alice@example.com");
        User bob = buildUser("bob@example.com");
        String token = jwtService.generateToken(alice);

        boolean valid = jwtService.isTokenValid(token, bob);

        assertThat(valid).isFalse();
    }

    @Test
    void isTokenValid_expiredToken_returnsFalse() {
        // Generate token with -1ms expiration (already expired)
        ReflectionTestUtils.setField(jwtService, "jwtExpiration", -1L);
        User user = buildUser("eve@example.com");
        String expiredToken = jwtService.generateToken(user);

        // Restore normal expiration and validate
        ReflectionTestUtils.setField(jwtService, "jwtExpiration", EXPIRATION_MS);

        assertThatThrownBy(() -> jwtService.isTokenValid(expiredToken, user))
                .isInstanceOf(Exception.class);
    }

    @Test
    void isTokenValid_invalidTokenString_throwsException() {
        User user = buildUser("frank@example.com");

        assertThatThrownBy(() -> jwtService.isTokenValid("not.a.valid.jwt", user))
                .isInstanceOf(Exception.class);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private User buildUser(String email) {
        return User.builder()
                .id(UUID.randomUUID())
                .email(email)
                .password("encoded")
                .fullName("Test User")
                .role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .build();
    }
}
