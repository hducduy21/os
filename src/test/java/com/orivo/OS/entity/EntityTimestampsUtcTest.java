package com.orivo.OS.entity;

import com.orivo.OS.support.JvmZone;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Entity lifecycle callbacks write UTC wall time even when the JVM default zone is not UTC (BUG-032).
 *
 * @author Claude Code
 */
class EntityTimestampsUtcTest {

    private JvmZone zone;
    private LocalDateTime before;

    @BeforeEach
    void setUp() {
        zone = JvmZone.vietnam();
        before = JvmZone.utcNow();
    }

    @AfterEach
    void tearDown() {
        zone.close();
    }

    private void assertUtcNow(LocalDateTime... values) {
        LocalDateTime after = JvmZone.utcNow();
        for (LocalDateTime value : values) {
            assertThat(value).isBetween(before, after);
        }
    }

    @Test
    void user_createAndUpdate() {
        User user = new User();
        user.onCreate();
        assertUtcNow(user.getCreatedAt(), user.getUpdatedAt());

        user.onUpdate();
        assertUtcNow(user.getUpdatedAt());
    }

    @Test
    void project_createAndUpdate() {
        Project project = new Project();
        project.onCreate();
        assertUtcNow(project.getCreatedAt(), project.getUpdatedAt());

        project.onUpdate();
        assertUtcNow(project.getUpdatedAt());
    }

    @Test
    void contract_createAndUpdate() {
        Contract contract = new Contract();
        contract.onCreate();
        contract.onUpdate();

        assertUtcNow(contract.getCreatedAt(), contract.getUpdatedAt());
    }

    @Test
    void contract_presetCreatedAt_isKept() {
        LocalDateTime preset = LocalDateTime.of(2026, 1, 1, 0, 0);
        Contract contract = Contract.builder().createdAt(preset).build();

        contract.onCreate();

        assertThat(contract.getCreatedAt()).isEqualTo(preset);
    }

    @Test
    void invoiceNotificationActivityAndReference_create() {
        Invoice invoice = new Invoice();
        Notification notification = new Notification();
        ProjectActivity activity = new ProjectActivity();
        ProjectReference reference = new ProjectReference();

        invoice.onCreate();
        notification.onCreate();
        activity.onCreate();
        reference.onCreate();

        assertUtcNow(invoice.getCreatedAt(), notification.getCreatedAt(), activity.getCreatedAt(),
                reference.getCreatedAt());
    }

    @Test
    void chatEntities_create() {
        ChatChannel channel = new ChatChannel();
        ChatChannelMember member = new ChatChannelMember();
        ChatMessage message = new ChatMessage();

        channel.onCreate();
        member.onCreate();
        message.onCreate();

        assertUtcNow(channel.getCreatedAt(), member.getJoinedAt(), message.getCreatedAt());
    }
}
