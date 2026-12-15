package com.sabrinadecker.scheduling.web;

import com.sabrinadecker.scheduling.security.OwnerUserDetails;
import com.sabrinadecker.scheduling.service.AuthService;
import com.sabrinadecker.scheduling.web.dto.AuthResponse;
import com.sabrinadecker.scheduling.web.dto.AuthStatusResponse;
import com.sabrinadecker.scheduling.web.dto.ChangePasswordRequest;
import com.sabrinadecker.scheduling.web.dto.LoginRequest;
import com.sabrinadecker.scheduling.web.dto.ResetPasswordRequest;
import com.sabrinadecker.scheduling.web.dto.SetupPasswordRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @GetMapping("/status")
    public AuthStatusResponse status(@RequestParam String username) {
        return authService.status(username);
    }

    @PostMapping("/setup-password")
    public AuthResponse setupPassword(@Valid @RequestBody SetupPasswordRequest request) {
        return authService.setupPassword(request);
    }

    @PostMapping("/reset-password")
    public AuthResponse resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        return authService.resetPassword(request);
    }

    @PostMapping("/change-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(
            @AuthenticationPrincipal OwnerUserDetails user,
            @Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(user.getUsername(), request);
    }
}
