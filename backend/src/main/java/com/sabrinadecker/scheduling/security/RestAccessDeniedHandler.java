package com.sabrinadecker.scheduling.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

@Component
public class RestAccessDeniedHandler implements AccessDeniedHandler {

    private static final Logger log = LoggerFactory.getLogger(RestAccessDeniedHandler.class);

    private final AuthErrorResponses errors;

    public RestAccessDeniedHandler(AuthErrorResponses errors) {
        this.errors = errors;
    }

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException)
            throws IOException {
        log.info("Access denied {} {}", request.getMethod(), request.getRequestURI());
        errors.write(response, HttpStatus.FORBIDDEN, "Você não tem permissão para esta ação.");
    }
}
