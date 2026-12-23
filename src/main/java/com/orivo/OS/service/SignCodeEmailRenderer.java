package com.orivo.OS.service;

import com.orivo.OS.entity.EmailOutbox;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.NotificationLinkTarget;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Renders the email with a signing code (US-119, US-120, SD-epic-3 §24.4) from the {@code i18n/notifications} bundles
 * (keys {@code email.CONTRACT_SIGN_CODE.*}, for a CR appendix {@code email.APPENDIX_SIGN_CODE.*}) with {@link EmailLayout}. The code is printed in the body only, never in the subject
 * or the preview text (both show on locked screens). The result must not be logged or stored.
 *
 * @author Claude Code
 */
@Component
@RequiredArgsConstructor
public class SignCodeEmailRenderer {

    private static final String CONTRACT_PREFIX = "email.CONTRACT_SIGN_CODE.";
    private static final String APPENDIX_PREFIX = "email.APPENDIX_SIGN_CODE.";

    private final NotificationMessages messages;
    private final PortalLinks portalLinks;

    /**
     * Renders the email of a signing code.
     *
     * @param issued the code
     * @return subject, text and HTML parts
     */
    public RenderedEmail render(IssuedSignCode issued) {
        EmailLanguage lang = issued.language() == null ? EmailLanguage.DEFAULT : issued.language();
        String projectName = EmailLayout.singleLine(issued.projectName(), NotificationFormat.NAME_MAX);
        boolean appendix = issued.changeRequestId() != null;
        String prefix = appendix ? APPENDIX_PREFIX : CONTRACT_PREFIX;
        Map<String, String> values = Map.of("projectName", projectName,
                "crCode", appendix ? issued.crCode() : "",
                "minutes", Long.toString(SigningCodeTx.TTL.toMinutes()));
        List<EmailLayout.Detail> details = new ArrayList<>();
        details.add(new EmailLayout.Detail(text(prefix + "label.code", lang, values), issued.code()));
        details.add(new EmailLayout.Detail(text(prefix + "label.projectName", lang, values), projectName));
        if (appendix) {
            details.add(new EmailLayout.Detail(text(prefix + "label.crCode", lang, values), issued.crCode()));
        }
        EmailLayout.Content content = new EmailLayout.Content(
                lang.code(),
                text(prefix + "headline", lang, values),
                messages.text("email.greeting.generic", lang, ""),
                text(prefix + "message", lang, values),
                details,
                text(prefix + "button", lang, values),
                appendix ? portalLinks.customerChangeRequest(issued.projectId(), issued.changeRequestId())
                        : portalLinks.forTarget(NotificationLinkTarget.CUSTOMER_PROJECT, issued.projectId()),
                messages.text("email.linkHint", lang, ""),
                text(prefix + "footer", lang, values),
                null,
                null,
                messages.text("email.brand", lang, "Orivo"));
        return new RenderedEmail(EmailLayout.singleLine(text(prefix + "subject", lang, values), EmailOutbox.SUBJECT_MAX),
                EmailLayout.text(content), EmailLayout.html(content));
    }

    private String text(String key, EmailLanguage lang, Map<String, String> values) {
        return NotificationContentRenderer.fill(messages.text(key, lang, ""), values);
    }
}
