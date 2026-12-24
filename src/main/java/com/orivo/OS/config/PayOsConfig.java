package com.orivo.OS.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import vn.payos.PayOS;

/**
 * Spring configuration that wires the {@link PayOS} client using credentials from
 * {@link PayOsProperties}.
 *
 * @author Claude Code
 */
@Configuration
@EnableConfigurationProperties({PayOsProperties.class, PaymentProperties.class})
public class PayOsConfig {

    /**
     * Creates the PayOS client used to create payment links and verify webhook signatures.
     *
     * @param props the PayOS connection properties
     * @return a configured {@link PayOS} client
     */
    @Bean
    public PayOS payOsClient(PayOsProperties props) {
        return new PayOS(props.getClientId(), props.getApiKey(), props.getChecksumKey());
    }
}
