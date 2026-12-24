package com.orivo.OS.entity;

import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.entity.converter.UserStatusConverter;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.UserStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Represents a registered user — either a team member (ADMIN) or a client business (CUSTOMER).
 *
 * @author Claude Code
 */
@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User implements UserDetails {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(unique = true, nullable = false)
    private String email;

    @Column(nullable = false)
    private String password;

    @Column(name = "full_name")
    private String fullName;

    private String phone;

    /** Business name — relevant for CUSTOMER accounts. */
    @Column(name = "company_name")
    private String companyName;

    /** Where the customer is based (074, US-126); has no effect for admins. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private CustomerCountry country = CustomerCountry.DEFAULT;

    /**
     * False only for an account created through Google that has not chosen its country yet (078, US-126): then
     * {@link #country} is provisional and no project may be created for the account.
     */
    @Column(name = "country_confirmed", nullable = false)
    @Builder.Default
    private boolean countryConfirmed = true;

    /** Optional professional title or headline shown on the profile. */
    @Column(name = "display_title")
    private String displayTitle;

    /**
     * HSL hue value (0-359) used to generate a consistent avatar colour.
     * Derived from the user's email hash and set on first persist.
     */
    @Column(name = "avatar_hue")
    private Integer avatarHue;

    /** R2 object key of the user's uploaded avatar image, e.g. {@code users/avts/<userId>.png}. */
    @Column(name = "avatar_key")
    private String avatarKey;

    /**
     * Signer info saved by the last successful contract regeneration (US-38, JSON); prefills the next one.
     * Independent of the login email, {@link #fullName} and {@link #phone}. Returned only on the user's own
     * profile.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "signer_info")
    private SignerInfo signerInfo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    /** Unknown stored values are read as INACTIVE (BUG-042), see {@link UserStatusConverter}. */
    @Convert(converter = UserStatusConverter.class)
    @Column(nullable = false)
    private UserStatus status;

    /**
     * Whether the user has accepted the Personal Data Processing Policy (Nghị định 13/2023/NĐ-CP).
     * Must be {@code true} before account creation is permitted.
     */
    @Column(name = "privacy_policy_accepted", nullable = false)
    private boolean privacyPolicyAccepted;

    /** Timestamp at which the user accepted the Personal Data Processing Policy. */
    @Column(name = "privacy_policy_accepted_at")
    private LocalDateTime privacyPolicyAcceptedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        createdAt = AppTime.nowUtc();
        updatedAt = AppTime.nowUtc();
        if (avatarHue == null && email != null) {
            avatarHue = (int) (Math.abs(email.hashCode()) % 360);
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = AppTime.nowUtc();
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    /** Returns the email as the login identifier. */
    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return status != UserStatus.BANNED;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return status == UserStatus.ACTIVE;
    }
}
