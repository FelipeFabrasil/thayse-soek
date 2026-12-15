package com.sabrinadecker.scheduling.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.sabrinadecker.scheduling.domain.OwnerUser;
import com.sabrinadecker.scheduling.repository.OwnerUserRepository;
import com.sabrinadecker.scheduling.service.AuthService;
import com.sabrinadecker.scheduling.web.dto.LoginRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
@TestPropertySource(
        properties = {
            "app.owner.username=thayse",
            "app.owner.name=Thayse Soek",
            "app.owner.password=thayse-teste-local",
            "app.owner.dev-username=",
            "app.owner.invite-code=unused-in-this-test"
        })
class OwnerSeedPasswordTest {

    @Autowired
    private OwnerUserRepository ownerUserRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AuthService authService;

    @Test
    void localSeedPasswordIsHashedAndAllowsUsernamePasswordLogin() {
        OwnerUser owner = ownerUserRepository.findByUsernameIgnoreCase("thayse").orElseThrow();
        assertThat(owner.getName()).isEqualTo("Thayse Soek");
        assertThat(owner.getPasswordHash()).isNotBlank();
        assertThat(owner.needsPasswordSetup()).isFalse();
        assertThat(passwordEncoder.matches("thayse-teste-local", owner.getPasswordHash())).isTrue();
        assertThat(owner.getEmail()).isEqualToIgnoringCase("thayse@users.local");
        assertThat(owner.getEmail()).doesNotContain("@gmail").doesNotContain("@hotmail");

        assertThat(authService.login(new LoginRequest("thayse", "thayse-teste-local")).token())
                .isNotBlank();
        assertThat(ownerUserRepository.count()).isEqualTo(1);
    }
}
