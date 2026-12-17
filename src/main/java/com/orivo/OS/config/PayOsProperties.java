package com.orivo.OS.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Binding for {@code app.payos.*} properties used to configure the PayOS payment gateway client.
 *
 * @author Claude Code
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.payos")
public class PayOsProperties {

    /** PayOS client ID issued for the merchant channel. */
    private String clientId;

    /** PayOS API key issued for the merchant channel. */
    private String apiKey;

    /** PayOS checksum key used to sign requests and verify webhook signatures. */
    private String checksumKey;

    /** URL the customer is redirected to after a successful payment. */
    private String returnUrl;

    /** URL the customer is redirected to if they cancel the payment. */
    private String cancelUrl;
}
