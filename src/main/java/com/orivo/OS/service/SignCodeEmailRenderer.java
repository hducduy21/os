package com.orivo.OS.service;

import com.orivo.OS.entity.EmailOutbox;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.NotificationLinkTarget;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Renders the email with a signing code (US-119, SD-epic-3 §24.4) from the {@code i18n/notifications} bundles (keys
 * {@code email.CONTRACT_SIGN_CODE.*}) with {@link EmailLayout}. The code is printed in the body only, never in the subject
 * or the preview text (both show on locked screens). The result must not be logged or stored.
 *
 * @author Claude Code
 */
@Component
@RequiredArgsConstructor
public class SignCodeEmailRenderer {

    private static final String PREFIX = "email.CONTRACT_SIGN_CODE.";

    private final NotificationMessages messages;
    private final PortalLinks portalLinks;

    /**
     * Renders the email of a contract signing code.
     *
     * @param issued the code
     * @return subject, text and HTML parts
     */
    public RenderedEmail render(IssuedSignCode issued) {
        EmailLanguage lang = issued.language() == null ? EmailLanguage.DEFAULT : issued.language();
        String projectName = EmailLayout.singleLine(issued.projectName(), NotificationFormat.NAME_MAX);
        Map<String, String> values = Map.of("projectName", projectName,
                "minutes", Long.toString(SigningCodeTx.TTL.toMinutes()));
        EmailLayout.Content content = new EmailLayout.Content(
                lang.code(),
                text("headline", lang, values),
                messages.text("email.greeting.generic", lang, ""),
                text("message", lang, values),
                List.of(new EmailLayout.Detail(text("label.code", lang, values), issued.code()),
                        new EmailLayout.Detail(text("label.projectName", lang, values), projectName)),
                text("button", lang, values),
                portalLinks.forTarget(NotificationLinkTarget.CUSTOMER_PROJECT, issued.projectId()),
                messages.text("email.linkHint", lang, ""),
                text("footer", lang, values),
                null,
                null,
                messages.text("email.brand", lang, "Orivo"));
        return new RenderedEmail(EmailLayout.singleLine(text("subject", lang, values), EmailOutbox.SUBJECT_MAX),
                EmailLayout.text(content), EmailLayout.html(content));
    }

    private String text(String part, EmailLanguage lang, Map<String, String> values) {
        return NotificationContentRenderer.fill(messages.text(PREFIX + part, lang, ""), values);
    }
}
