package com.orivo.OS.service.impl;

import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.config.JwtService;
import com.orivo.OS.dto.request.LoginRequest;
import com.orivo.OS.dto.request.RefreshTokenRequest;
import com.orivo.OS.dto.request.RegisterRequest;
import com.orivo.OS.dto.response.AuthResponse;
import com.orivo.OS.entity.NotificationPreference;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.DataConflicts;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.repository.NotificationPreferenceRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.AuthService;
import com.orivo.OS.service.ChatService;
import com.orivo.OS.service.CustomerCountries;
import com.orivo.OS.service.EmailNormalizer;
import com.orivo.OS.service.LoginAttemptService;
import com.orivo.OS.service.RefreshTokenService;
import com.orivo.OS.service.UserStatusPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * Handles authentication flows and implements {@link UserDetailsService} for Spring Security.
 *
 * @author Claude Code
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuthServiceImpl implements AuthService, UserDetailsService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final NotificationPreferenceRepository notificationPreferenceRepository;
    private final ChatService chatService;
    private final UserStatusPolicy userStatusPolicy;
    private final LoginAttemptService loginAttemptService;

    /**
     * Fixed BCrypt hash (cost 10, same as {@code BCryptPasswordEncoder} default) compared against when
     * the email is unknown, so the response time does not reveal whether an account exists (US-7).
     */
    static final String DUMMY_PASSWORD_HASH = "$2a$10$Y2yNnHCxQSNrb3qF8jMzZuhALzKj8v.Ut6RGW/DFxwPEyc.u6Aeia";

    /**
     * Loads a user by email for Spring Security authentication.
     *
     * @param email the user's email address
     * @return the UserDetails of the found user
     * @throws UsernameNotFoundException if no user with that email exists
     */
    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        log.info("loadUserByUsername - start");
        UserDetails user = userRepository.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("User not found: " + email));
        log.info("loadUserByUsername - end");
        return user;
    }

    /**
     * Authenticates a user with their email and password and returns JWT and refresh tokens.
     * Throttled (US-7): one attempt is reserved atomically on the email/IP keys before any lookup or
     * password check (locked -> 429; BUG-050: a parallel burst cannot exceed the limit); unknown email
     * and bad password keep the reservation as a failure (unknown email compared against a dummy hash for equal
     * timing, same 401); a correct password of a BANNED/INACTIVE user is 403 and released (not
     * counted); success clears the email counter and releases the IP slot.
     *
     * @param request  login credentials
     * @param clientIp the client IP used as throttle key (null skips the IP key)
     * @return authentication response with both tokens and user details
     */
    @Override
    public AuthResponse login(LoginRequest request, String clientIp) {
        log.info("login - start");
        String email = request.getEmail();
        LoginAttemptService.Attempt attempt = loginAttemptService.tryAcquire(email, clientIp);

        User user;
        boolean settled = false;
        try {
            String rawPassword = request.getPassword() == null ? "" : request.getPassword();
            user = userRepository.findByEmail(email).orElse(null);
            if (user == null) {
                passwordMatches(rawPassword, DUMMY_PASSWORD_HASH);
                settled = true; // failure: the reserved slot stays counted
                throw new AppException(ErrorCode.INVALID_CREDENTIALS);
            }
            if (!passwordMatches(rawPassword, user.getPassword())) {
                settled = true; // failure: the reserved slot stays counted
                throw new AppException(ErrorCode.INVALID_CREDENTIALS);
            }

            userStatusPolicy.check(user);
            loginAttemptService.onSuccess(attempt);
            settled = true;
        } finally {
            if (!settled) {
                // BANNED/INACTIVE with the correct password, or an unexpected error: not a failure
                loginAttemptService.release(attempt);
            }
        }

        String accessToken = jwtService.generateAccessToken(user);
        String refreshToken = refreshTokenService.issue(user);
        log.info("login - end");
        return buildAuthResponse(accessToken, refreshToken, user);
    }

    /**
     * Registers a new customer account and returns JWT and refresh tokens. The email is stored normalized
     * (trimmed, lower-case) and checked case-insensitively (BUG-063); a parallel duplicate that loses the
     * {@code users.email} unique constraint also gets 409 {@code EMAIL_ALREADY_EXISTS}. Saves the country (absent =
     * VIETNAM) and starts the email language from the chosen language, else from the country (US-126).
     *
     * @param request registration details
     * @return authentication response with both tokens and new user details
     */
    @Override
    public AuthResponse register(RegisterRequest request) {
        log.info("register - start");
        if (!request.isPrivacyPolicyAccepted()) {
            // US-13 (Decree 13/2023): consent is required before any account is created
            throw new AppException(ErrorCode.PRIVACY_POLICY_NOT_ACCEPTED);
        }
        CustomerCountry country = CustomerCountries.parse(request.getCountry(), CustomerCountry.DEFAULT);
        EmailLanguage emailLanguage = CustomerCountries.emailLanguage(request.getLanguage(), country);
        String email = EmailNormalizer.normalize(request.getEmail());
        if (userRepository.existsByEmail(email)) {
            throw new AppException(ErrorCode.EMAIL_ALREADY_EXISTS);
        }

        LocalDateTime now = AppTime.nowUtc();
        User user = User.builder()
                .email(email)
                .password(encodePassword(request.getPassword()))
                .fullName(request.getFullName())
                .phone(request.getPhone())
                .companyName(request.getCompanyName())
                .country(country)
                .role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .privacyPolicyAccepted(true)
                .privacyPolicyAcceptedAt(now)
                .build();

        User savedUser = saveNewUser(user);

        notificationPreferenceRepository.save(NotificationPreference.builder()
                .user(savedUser)
                .emailLanguage(emailLanguage)
                .build());
        chatService.createSupportChannel(savedUser);

        String accessToken = jwtService.generateAccessToken(savedUser);
        String refreshToken = refreshTokenService.issue(savedUser);
        log.info("register - end");
        return buildAuthResponse(accessToken, refreshToken, savedUser);
    }

    /**
     * Exchanges a refresh token for a new access + refresh pair of the same session (stateless,
     * US-5). The presented refresh token is not revoked; the session is capped at
     * {@code auth_time + app.jwt.max-session}.
     *
     * @param request the current refresh token
     * @return new access token, new refresh token, and user details
     */
    @Override
    public AuthResponse refreshToken(RefreshTokenRequest request) {
        log.info("refreshToken - start");
        RefreshTokenService.RefreshedSession session = refreshTokenService.refresh(request.getRefreshToken());
        log.info("refreshToken - end");
        return buildAuthResponse(session.accessToken(), session.refreshToken(), session.user());
    }

    /**
     * Acknowledges a logout. Tokens are stateless, so nothing is revoked server-side and the token
     * is not inspected: the call always succeeds and the client discards its tokens (US-5).
     *
     * @param request the client's refresh token (ignored)
     */
    @Override
    public void logout(RefreshTokenRequest request) {
        log.info("logout - start");
        log.info("logout - end");
    }

    /**
     * Compares a raw password with a stored hash. The BCrypt encoder rejects passwords over 72 bytes with an
     * {@link IllegalArgumentException} (US-9); such a password can never match, so it counts as a mismatch
     * (login answers 401 {@code INVALID_CREDENTIALS}).
     *
     * @param rawPassword the submitted password (not null)
     * @param hash        the stored BCrypt hash
     * @return true only if the password matches
     */
    boolean passwordMatches(String rawPassword, String hash) {
        try {
            return passwordEncoder.matches(rawPassword, hash);
        } catch (IllegalArgumentException ex) {
            log.warn("passwordMatches - password rejected by the encoder");
            return false;
        }
    }

    /**
     * Hashes a registration password. The BCrypt encoder rejects passwords over 72 bytes (possible within 72
     * characters when multi-byte characters are used) with an {@link IllegalArgumentException}, mapped to
     * 400 {@code VALIDATION_ERROR} with {@code fieldErrors.password} (US-9).
     *
     * @param rawPassword the validated registration password
     * @return the BCrypt hash
     * @throws FieldValidationException when the encoder rejects the password
     */
    String encodePassword(String rawPassword) {
        try {
            return passwordEncoder.encode(rawPassword);
        } catch (IllegalArgumentException ex) {
            log.warn("encodePassword - password rejected by the encoder");
            throw new FieldValidationException("password", "must be at most 72 bytes");
        }
    }

    private AuthResponse buildAuthResponse(String accessToken, String refreshToken, User user) {
        return AuthResponse.builder()
                .token(accessToken)
                .tokenType("Bearer")
                .refreshToken(refreshToken)
                .userId(user.getId())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .role(user.getRole().name())
                .country(user.getCountry())
                .countryConfirmed(user.isCountryConfirmed())
                .build();
    }

    /**
     * Inserts a new user; a lost race on the {@code users.email} unique constraint (parallel registration
     * of the same email) becomes 409 {@code EMAIL_ALREADY_EXISTS}, any other violation is rethrown.
     *
     * @param user the new user
     * @return the saved user
     */
    User saveNewUser(User user) {
        try {
            return userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            if (DataConflicts.isUserEmailDuplicate(ex)) {
                log.warn("saveNewUser - duplicate email lost the unique-constraint race");
                throw new AppException(ErrorCode.EMAIL_ALREADY_EXISTS);
            }
            throw ex;
        }
    }
}
