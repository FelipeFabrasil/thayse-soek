package com.sabrinadecker.scheduling.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/**
 * Unauthenticated API calls must be 401 (not Spring's default empty 403).
 */
@Component
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private static final Logger log = LoggerFactory.getLogger(RestAuthenticationEntryPoint.class);

    private final AuthErrorResponses errors;

    public RestAuthenticationEntryPoint(AuthErrorResponses errors) {
        this.errors = errors;
    }

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException)
            throws IOException {
        log.info(
                "Unauthenticated {} {} ({})",
                request.getMethod(),
                request.getRequestURI(),
                authException.getClass().getSimpleName());
        errors.write(
                response, HttpStatus.UNAUTHORIZED, "Sessão expirada ou inválida. Entre de novo.");
    }
}
