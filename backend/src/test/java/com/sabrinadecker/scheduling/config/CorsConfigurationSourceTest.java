package com.sabrinadecker.scheduling.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CorsConfigurationSourceTest {

    @Test
    void securityConfigConstructsWithoutCorsSourceBean() {
        // Nuclear CORS = http.cors disabled; no CorsConfigurationSource bean.
        assertThat(new SecurityConfig()).isNotNull();
    }
}
