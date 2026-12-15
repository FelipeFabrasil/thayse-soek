package com.sabrinadecker.scheduling.service;

import com.sabrinadecker.scheduling.domain.OwnerUser;
import com.sabrinadecker.scheduling.repository.OwnerUserRepository;
import com.sabrinadecker.scheduling.security.JwtService;
import com.sabrinadecker.scheduling.security.OwnerUserDetails;
import com.sabrinadecker.scheduling.web.dto.AuthResponse;
import com.sabrinadecker.scheduling.web.dto.AuthStatusResponse;
import com.sabrinadecker.scheduling.web.dto.ChangePasswordRequest;
import com.sabrinadecker.scheduling.web.dto.LoginRequest;
import com.sabrinadecker.scheduling.web.dto.ResetPasswordRequest;
import com.sabrinadecker.scheduling.web.dto.SetupPasswordRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final OwnerUserRepository ownerUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final String ownerInviteCode;

    public AuthService(
            AuthenticationManager authenticationManager,
            JwtService jwtService,
            OwnerUserRepository ownerUserRepository,
            PasswordEncoder passwordEncoder,
            @Value("${app.owner.invite-code}") String ownerInviteCode) {
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.ownerUserRepository = ownerUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.ownerInviteCode = ownerInviteCode;
    }

    public AuthResponse login(LoginRequest request) {
        String username = normalizeUsername(request.username());
        OwnerUser owner = ownerUserRepository
                .findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Credenciais inválidas"));
        if (owner.needsPasswordSetup()) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Primeiro acesso: defina sua senha com o código de convite");
        }
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(owner.getUsername(), request.password()));
        OwnerUserDetails principal = (OwnerUserDetails) authentication.getPrincipal();
        return issueToken(principal);
    }

    /**
     * Whether the given username still needs first-access password setup.
     * Unknown usernames return {@code false} (same as "already set") to avoid leaking accounts.
     */
    public AuthStatusResponse status(String username) {
        if (username == null || username.isBlank()) {
            return new AuthStatusResponse(false);
        }
        boolean needs = ownerUserRepository
                .findByUsernameIgnoreCase(normalizeUsername(username))
                .map(OwnerUser::needsPasswordSetup)
                .orElse(false);
        return new AuthStatusResponse(needs);
    }

    @Transactional
    public AuthResponse setupPassword(SetupPasswordRequest request) {
        String username = normalizeUsername(request.username());
        OwnerUser owner = ownerUserRepository
                .findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Não foi possível definir a senha"));

        if (!owner.needsPasswordSetup()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Senha já definida. Faça login com usuário e senha.");
        }

        requireValidInviteCode(request.inviteCode());
        requireStrongPassword(request.password());

        owner.setPasswordHash(passwordEncoder.encode(request.password()));
        owner.setMustChangePassword(false);
        ownerUserRepository.save(owner);

        return issueToken(new OwnerUserDetails(owner));
    }

    /**
     * Forgotten-password reset using the same server-side {@code OWNER_INVITE_CODE}.
     * Works even when a password already exists.
     */
    @Transactional
    public AuthResponse resetPassword(ResetPasswordRequest request) {
        String username = normalizeUsername(request.username());
        OwnerUser owner = ownerUserRepository
                .findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Não foi possível redefinir a senha"));

        requireValidInviteCode(request.inviteCode());
        requireStrongPassword(request.password());

        owner.setPasswordHash(passwordEncoder.encode(request.password()));
        owner.setMustChangePassword(false);
        ownerUserRepository.save(owner);

        return issueToken(new OwnerUserDetails(owner));
    }

    @Transactional
    public void changePassword(String username, ChangePasswordRequest request) {
        OwnerUser owner = ownerUserRepository
                .findByUsernameIgnoreCase(normalizeUsername(username))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Não autenticado"));

        if (owner.needsPasswordSetup() || owner.getPasswordHash() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Defina a senha pelo primeiro acesso antes de alterá-la");
        }

        if (!passwordEncoder.matches(request.currentPassword(), owner.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Senha atual incorreta");
        }

        requireStrongPassword(request.newPassword());
        if (passwordEncoder.matches(request.newPassword(), owner.getPasswordHash())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "A nova senha deve ser diferente da atual");
        }

        owner.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        owner.setMustChangePassword(false);
        ownerUserRepository.save(owner);
    }

    private AuthResponse issueToken(OwnerUserDetails principal) {
        String token =
                jwtService.generateToken(principal.getUsername(), principal.getOwner().getId());
        return new AuthResponse(token, principal.getUsername(), principal.getOwner().getName());
    }

    private void requireValidInviteCode(String provided) {
        if (ownerInviteCode == null
                || ownerInviteCode.isBlank()
                || !inviteCodeMatches(ownerInviteCode, provided)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Código de convite inválido");
        }
    }

    private static void requireStrongPassword(String password) {
        if (password == null || password.length() < 8) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Senha deve ter pelo menos 8 caracteres");
        }
    }

    /** Trim and collapse internal whitespace; case is preserved for storage / JWT. */
    static String normalizeUsername(String username) {
        if (username == null) {
            return "";
        }
        return username.trim().replaceAll("\\s+", " ");
    }

    private static boolean inviteCodeMatches(String expected, String provided) {
        if (provided == null) {
            return false;
        }
        byte[] a = expected.strip().getBytes(StandardCharsets.UTF_8);
        byte[] b = provided.strip().getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(a, b);
    }
}
