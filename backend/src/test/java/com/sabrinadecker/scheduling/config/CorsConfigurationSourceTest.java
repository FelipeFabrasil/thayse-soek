package com.sabrinadecker.scheduling.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;

class CorsConfigurationSourceTest {

    @Test
    void allowsSslipOriginViaHttpsWildcardPattern() {
        SecurityConfig config = new SecurityConfig();
        CorsConfigurationSource source =
                config.corsConfigurationSource("https://thayse-soek.187-4-209-52.sslip.io");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/reset-password");
        CorsConfiguration cors = source.getCorsConfiguration(request);
        assertThat(cors).isNotNull();
        assertThat(cors.getAllowCredentials()).isFalse();
        assertThat(cors.checkOrigin("https://thayse-soek.187-4-209-52.sslip.io"))
                .isEqualTo("https://thayse-soek.187-4-209-52.sslip.io");
        assertThat(cors.checkOrigin("https://other.example.com")).isEqualTo("https://other.example.com");
    }
}
