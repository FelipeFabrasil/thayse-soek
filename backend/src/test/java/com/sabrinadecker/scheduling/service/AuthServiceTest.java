package com.sabrinadecker.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sabrinadecker.scheduling.config.DataSeeder;
import com.sabrinadecker.scheduling.domain.OwnerUser;
import com.sabrinadecker.scheduling.repository.OwnerUserRepository;
import com.sabrinadecker.scheduling.web.dto.AuthResponse;
import com.sabrinadecker.scheduling.web.dto.AuthStatusResponse;
import com.sabrinadecker.scheduling.web.dto.ChangePasswordRequest;
import com.sabrinadecker.scheduling.web.dto.LoginRequest;
import com.sabrinadecker.scheduling.web.dto.ResetPasswordRequest;
import com.sabrinadecker.scheduling.web.dto.SetupPasswordRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class AuthServiceTest {

    private static final String OWNER_USERNAME = "Test Owner";
    private static final String DEV_USERNAME = "Felipe Fabrasil";
    private static final String DEV_PLACEHOLDER_EMAIL = "felipe-fabrasil@users.local";

    @Autowired
    private AuthService authService;

    @Autowired
    private OwnerUserRepository ownerUserRepository;

    @Autowired
    private DataSeeder dataSeeder;

    @BeforeEach
    void ensureOwnerNeedsSetup() {
        OwnerUser owner = ownerUserRepository
                .findByUsernameIgnoreCase(OWNER_USERNAME)
                .orElseThrow();
        owner.setPasswordHash(null);
        owner.setMustChangePassword(true);
        ownerUserRepository.save(owner);
    }

    @Test
    void statusReportsNeedsSetupForSeededOwner() {
        AuthStatusResponse status = authService.status(OWNER_USERNAME);
        assertThat(status.needsPasswordSetup()).isTrue();
    }

    @Test
    void statusHidesUnknownUsernames() {
        assertThat(authService.status("Nobody Else").needsPasswordSetup()).isFalse();
    }

    @Test
    void setupPasswordWithInviteIssuesToken() {
        AuthResponse response = authService.setupPassword(
                new SetupPasswordRequest(OWNER_USERNAME, "test-invite-code", "minhasenha1"));

        assertThat(response.token()).isNotBlank();
        assertThat(response.username()).isEqualToIgnoringCase(OWNER_USERNAME);
        assertThat(authService.status(OWNER_USERNAME).needsPasswordSetup()).isFalse();

        AuthResponse login = authService.login(new LoginRequest(OWNER_USERNAME, "minhasenha1"));
        assertThat(login.token()).isNotBlank();
    }

    @Test
    void setupPasswordRejectsBadInvite() {
        assertThatThrownBy(() -> authService.setupPassword(
                        new SetupPasswordRequest(OWNER_USERNAME, "wrong-code", "minhasenha1")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.UNAUTHORIZED));
    }

    @Test
    void loginBlockedUntilPasswordSetup() {
        assertThatThrownBy(() -> authService.login(new LoginRequest(OWNER_USERNAME, "anything")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(rse.getReason()).contains("Primeiro acesso");
                });
    }

    @Test
    void resetPasswordWithInviteWorksAfterSetup() {
        authService.setupPassword(
                new SetupPasswordRequest(OWNER_USERNAME, "test-invite-code", "minhasenha1"));

        AuthResponse reset = authService.resetPassword(
                new ResetPasswordRequest(OWNER_USERNAME, "test-invite-code", "novasenha99"));

        assertThat(reset.token()).isNotBlank();
        AuthResponse login = authService.login(new LoginRequest(OWNER_USERNAME, "novasenha99"));
        assertThat(login.token()).isNotBlank();
    }

    @Test
    void changePasswordRequiresCurrentPassword() {
        authService.setupPassword(
                new SetupPasswordRequest(OWNER_USERNAME, "test-invite-code", "minhasenha1"));

        authService.changePassword(
                OWNER_USERNAME, new ChangePasswordRequest("minhasenha1", "outrasenha2"));

        AuthResponse login = authService.login(new LoginRequest(OWNER_USERNAME, "outrasenha2"));
        assertThat(login.token()).isNotBlank();

        assertThatThrownBy(() -> authService.changePassword(
                        OWNER_USERNAME, new ChangePasswordRequest("errada", "maisumasenha")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.UNAUTHORIZED));
    }

    @Test
    void seederCreatesDevOwnerWithoutPasswordAndLeavesPrimaryUntouched() {
        OwnerUser dev = ownerUserRepository
                .findByUsernameIgnoreCase(DEV_USERNAME)
                .orElseThrow();
        assertThat(dev.getPasswordHash()).isNull();
        assertThat(dev.needsPasswordSetup()).isTrue();
        assertThat(dev.getUsername()).isEqualTo(DEV_USERNAME);
        assertThat(dev.getEmail()).isEqualToIgnoringCase(DEV_PLACEHOLDER_EMAIL);
        assertThat(dev.getName()).isNotBlank();
        assertThat(dev.getCreatedAt()).isNotNull();

        OwnerUser owner = ownerUserRepository.findByUsernameIgnoreCase(OWNER_USERNAME).orElseThrow();
        assertThat(owner.getEmail()).isNotBlank();
        assertThat(dev.getEmail()).isNotEqualToIgnoringCase(owner.getEmail());
        assertThat(ownerUserRepository.count()).isGreaterThanOrEqualTo(2);
    }

    @Test
    void ownerUserEmailIsNotNull() {
        OwnerUser row = new OwnerUser();
        row.setUsername("Constraint Null Email");
        row.setName("Constraint Null Email");
        row.setMustChangePassword(true);
        assertThatThrownBy(() -> ownerUserRepository.saveAndFlush(row))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void ownerUserEmailIsUnique() {
        OwnerUser row = new OwnerUser();
        row.setUsername("Constraint Dup Email");
        row.setName("Constraint Dup Email");
        row.setEmail(DEV_PLACEHOLDER_EMAIL);
        row.setMustChangePassword(true);
        assertThatThrownBy(() -> ownerUserRepository.saveAndFlush(row))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void seedDevOwnerDoesNotCrashApiWhenEmailCollides() {
        OwnerUser felipe = ownerUserRepository.findByUsernameIgnoreCase(DEV_USERNAME).orElseThrow();
        String email = felipe.getEmail();
        ownerUserRepository.delete(felipe);
        ownerUserRepository.flush();

        OwnerUser clash = new OwnerUser();
        clash.setUsername("Clash User");
        clash.setEmail(email);
        clash.setName("Clash User");
        clash.setMustChangePassword(true);
        ownerUserRepository.saveAndFlush(clash);

        dataSeeder.run();

        assertThat(ownerUserRepository.findByUsernameIgnoreCase(OWNER_USERNAME)).isPresent();
        assertThat(ownerUserRepository.findByUsernameIgnoreCase(DEV_USERNAME)).isEmpty();
        assertThat(ownerUserRepository.findByEmailIgnoreCase(email)).isPresent();
    }

    @Test
    void twoUsersSetupLoginAndResetAreIndependent() {
        authService.setupPassword(
                new SetupPasswordRequest(OWNER_USERNAME, "test-invite-code", "senhadona1"));

        assertThat(authService.status(DEV_USERNAME).needsPasswordSetup()).isTrue();
        assertThat(authService.status("felipe fabrasil").needsPasswordSetup()).isTrue();

        AuthResponse felipeSetup = authService.setupPassword(
                new SetupPasswordRequest("felipe fabrasil", "test-invite-code", "senhadev99"));
        assertThat(felipeSetup.token()).isNotBlank();
        assertThat(felipeSetup.username()).isEqualToIgnoringCase(DEV_USERNAME);
        assertThat(authService.status(DEV_USERNAME).needsPasswordSetup()).isFalse();
        assertThat(authService.status(OWNER_USERNAME).needsPasswordSetup()).isFalse();

        AuthResponse ownerLogin = authService.login(new LoginRequest(OWNER_USERNAME, "senhadona1"));
        AuthResponse felipeLogin =
                authService.login(new LoginRequest("FELIPE FABRASIL", "senhadev99"));
        assertThat(ownerLogin.token()).isNotBlank();
        assertThat(felipeLogin.token()).isNotBlank();
        assertThat(ownerLogin.username()).isNotEqualToIgnoringCase(felipeLogin.username());

        authService.resetPassword(
                new ResetPasswordRequest(DEV_USERNAME, "test-invite-code", "outradev88"));

        assertThat(authService.login(new LoginRequest(OWNER_USERNAME, "senhadona1")).token())
                .isNotBlank();
        assertThatThrownBy(() -> authService.login(new LoginRequest(DEV_USERNAME, "senhadev99")))
                .isInstanceOf(BadCredentialsException.class);
        assertThat(authService.login(new LoginRequest("Felipe Fabrasil", "outradev88")).token())
                .isNotBlank();

        authService.resetPassword(
                new ResetPasswordRequest(OWNER_USERNAME, "test-invite-code", "novadona11"));

        assertThat(authService.login(new LoginRequest(DEV_USERNAME, "outradev88")).token())
                .isNotBlank();
        assertThatThrownBy(() -> authService.login(new LoginRequest(OWNER_USERNAME, "senhadona1")))
                .isInstanceOf(BadCredentialsException.class);
        assertThat(authService.login(new LoginRequest(OWNER_USERNAME, "novadona11")).token())
                .isNotBlank();
    }

    @Test
    void resetUnknownUsernameDoesNotChangeEitherOwner() {
        authService.setupPassword(
                new SetupPasswordRequest(OWNER_USERNAME, "test-invite-code", "senhadona1"));
        authService.setupPassword(
                new SetupPasswordRequest(DEV_USERNAME, "test-invite-code", "senhadev99"));

        assertThatThrownBy(() -> authService.resetPassword(
                        new ResetPasswordRequest("Nobody Else", "test-invite-code", "hackerpass")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.UNAUTHORIZED));

        assertThat(authService.login(new LoginRequest(OWNER_USERNAME, "senhadona1")).token())
                .isNotBlank();
        assertThat(authService.login(new LoginRequest(DEV_USERNAME, "senhadev99")).token())
                .isNotBlank();
    }

    @Test
    void reseedingDoesNotResetExistingPasswords() {
        authService.setupPassword(
                new SetupPasswordRequest(OWNER_USERNAME, "test-invite-code", "senhadona1"));
        authService.setupPassword(
                new SetupPasswordRequest(DEV_USERNAME, "test-invite-code", "senhadev99"));
        String ownerHash = ownerUserRepository
                .findByUsernameIgnoreCase(OWNER_USERNAME)
                .orElseThrow()
                .getPasswordHash();
        String devHash = ownerUserRepository
                .findByUsernameIgnoreCase(DEV_USERNAME)
                .orElseThrow()
                .getPasswordHash();

        dataSeeder.run();

        OwnerUser owner = ownerUserRepository.findByUsernameIgnoreCase(OWNER_USERNAME).orElseThrow();
        OwnerUser dev = ownerUserRepository.findByUsernameIgnoreCase(DEV_USERNAME).orElseThrow();
        assertThat(owner.getPasswordHash()).isEqualTo(ownerHash);
        assertThat(dev.getPasswordHash()).isEqualTo(devHash);
        assertThat(owner.needsPasswordSetup()).isFalse();
        assertThat(dev.needsPasswordSetup()).isFalse();
        assertThat(ownerUserRepository.count()).isEqualTo(2);
        assertThat(authService.login(new LoginRequest(OWNER_USERNAME, "senhadona1")).token())
                .isNotBlank();
        assertThat(authService.login(new LoginRequest(DEV_USERNAME, "senhadev99")).token())
                .isNotBlank();
    }

    @Test
    void setupDevOwnerRejectsBadInviteWithoutTouchingPrimary() {
        authService.setupPassword(
                new SetupPasswordRequest(OWNER_USERNAME, "test-invite-code", "senhadona1"));

        assertThatThrownBy(() -> authService.setupPassword(
                        new SetupPasswordRequest(DEV_USERNAME, "wrong-code", "senhadev99")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.UNAUTHORIZED));

        assertThat(authService.status(DEV_USERNAME).needsPasswordSetup()).isTrue();
        assertThat(authService.login(new LoginRequest(OWNER_USERNAME, "senhadona1")).token())
                .isNotBlank();
    }
}
