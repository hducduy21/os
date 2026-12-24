package com.orivo.OS.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.handler.MappedInterceptor;
import org.springframework.web.util.ServletRequestPathUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link OpenInViewConfig} (US-119): the code request, which waits for SMTP, has no open-in-view.
 *
 * @author Claude Code
 */
class OpenInViewConfigTest {

    @ParameterizedTest
    @CsvSource({
            "/api/projects/1b4e28ba-2fa1-11d2-883f-0016d3cca427/contract/sign-code, false",
            "/api/projects/1b4e28ba-2fa1-11d2-883f-0016d3cca427/contract/customer-sign, true",
            "/api/projects/1b4e28ba-2fa1-11d2-883f-0016d3cca427, true"})
    void openInView_appliesToEveryPathButTheCodeRequest(String path, boolean applies) {
        OpenInViewConfig config = new OpenInViewConfig();
        Registry registry = new Registry();
        config.openInViewConfigurer(new OpenEntityManagerInViewInterceptor()).addInterceptors(registry);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        ServletRequestPathUtils.parseAndCache(request);

        assertThat(registry.all()).hasSize(1).allSatisfy(interceptor ->
                assertThat(((MappedInterceptor) interceptor).matches(request)).isEqualTo(applies));
    }

    @Test
    void interceptorBean_isProvided_soBootDoesNotRegisterItsOwn() {
        assertThat(new OpenInViewConfig().openEntityManagerInViewInterceptor()).isNotNull();
    }

    private static final class Registry extends InterceptorRegistry {
        List<Object> all() {
            return getInterceptors();
        }
    }
}
