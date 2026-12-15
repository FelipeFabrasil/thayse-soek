package com.sabrinadecker.scheduling.security;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);

    private final JwtService jwtService;
    private final OwnerUserDetailsService userDetailsService;
    private final AuthErrorResponses authErrorResponses;

    public JwtAuthenticationFilter(
            JwtService jwtService,
            OwnerUserDetailsService userDetailsService,
            AuthErrorResponses authErrorResponses) {
        this.jwtService = jwtService;
        this.userDetailsService = userDetailsService;
        this.authErrorResponses = authErrorResponses;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = header.substring(7).trim();
        if (token.isEmpty()) {
            reject(response, HttpStatus.UNAUTHORIZED, "Sessão inválida. Entre de novo.");
            return;
        }

        try {
            String username = jwtService.extractUsername(token);
            if (username == null || username.isBlank()) {
                reject(response, HttpStatus.UNAUTHORIZED, "Sessão inválida. Entre de novo.");
                return;
            }
            UserDetails userDetails = userDetailsService.loadUserByUsername(username);
            if (userDetails instanceof OwnerUserDetails ownerDetails
                    && ownerDetails.getOwner().needsPasswordSetup()) {
                log.info("JWT rejected (password setup required) for {}", request.getRequestURI());
                reject(response, HttpStatus.UNAUTHORIZED, "Defina sua senha para continuar.");
                return;
            }
            if (SecurityContextHolder.getContext().getAuthentication() == null) {
                UsernamePasswordAuthenticationToken auth =
                        new UsernamePasswordAuthenticationToken(
                                userDetails, null, userDetails.getAuthorities());
                auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(auth);
            }
        } catch (ExpiredJwtException ex) {
            log.info("JWT expired for {} {}", request.getMethod(), request.getRequestURI());
            reject(response, HttpStatus.UNAUTHORIZED, "Sessão expirada. Entre de novo.");
            return;
        } catch (JwtException | IllegalArgumentException | UsernameNotFoundException ex) {
            log.info(
                    "JWT rejected for {} {}: {}",
                    request.getMethod(),
                    request.getRequestURI(),
                    ex.getClass().getSimpleName());
            reject(response, HttpStatus.UNAUTHORIZED, "Sessão inválida. Entre de novo.");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private void reject(HttpServletResponse response, HttpStatus status, String message) throws IOException {
        SecurityContextHolder.clearContext();
        authErrorResponses.write(response, status, message);
    }
}
