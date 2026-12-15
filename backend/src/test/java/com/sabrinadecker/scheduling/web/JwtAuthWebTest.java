package com.sabrinadecker.scheduling.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sabrinadecker.scheduling.domain.OwnerUser;
import com.sabrinadecker.scheduling.repository.OwnerUserRepository;
import com.sabrinadecker.scheduling.security.JwtService;
import com.sabrinadecker.scheduling.service.AuthService;
import com.sabrinadecker.scheduling.web.dto.SetupPasswordRequest;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class JwtAuthWebTest {

    private static final String OWNER_USERNAME = "Test Owner";
    private static final String TEST_SECRET = "test-secret-key-at-least-thirty-two-characters";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private OwnerUserRepository ownerUserRepository;

    @BeforeEach
    void ensureOwnerHasPassword() {
        OwnerUser owner =
                ownerUserRepository.findByUsernameIgnoreCase(OWNER_USERNAME).orElseThrow();
        if (owner.needsPasswordSetup()) {
            authService.setupPassword(
                    new SetupPasswordRequest(OWNER_USERNAME, "test-invite-code", "senhateste1"));
        }
    }

    @Test
    void appointmentsWithoutTokenAreUnauthorizedNotForbidden() throws Exception {
        mockMvc.perform(get("/api/appointments"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Sessão expirada ou inválida. Entre de novo."));
    }

    @Test
    void appointmentsWithExpiredTokenAreUnauthorized() throws Exception {
        mockMvc.perform(get("/api/appointments").header("Authorization", "Bearer " + expiredToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Sessão expirada. Entre de novo."));
    }

    @Test
    void appointmentsWithGarbageTokenAreUnauthorized() throws Exception {
        mockMvc.perform(get("/api/appointments").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Sessão inválida. Entre de novo."));
    }

    @Test
    void appointmentsAcceptCurrentOwnerToken() throws Exception {
        mockMvc.perform(get("/api/appointments").header("Authorization", "Bearer " + issueFreshToken()))
                .andExpect(status().isOk());
    }

    @Test
    void appointmentsRejectTokenWhenOwnerNeedsPasswordSetup() throws Exception {
        String token = issueFreshToken();
        OwnerUser owner =
                ownerUserRepository.findByUsernameIgnoreCase(OWNER_USERNAME).orElseThrow();
        owner.setPasswordHash(null);
        owner.setMustChangePassword(true);
        ownerUserRepository.save(owner);

        mockMvc.perform(get("/api/appointments").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Defina sua senha para continuar."));
    }

    private String issueFreshToken() {
        OwnerUser owner =
                ownerUserRepository.findByUsernameIgnoreCase(OWNER_USERNAME).orElseThrow();
        return jwtService.generateToken(owner.getUsername(), owner.getId());
    }

    private String expiredToken() {
        SecretKey key = Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8));
        Date now = new Date();
        return Jwts.builder()
                .subject(OWNER_USERNAME)
                .issuedAt(new Date(now.getTime() - 7_200_000))
                .expiration(new Date(now.getTime() - 3_600_000))
                .signWith(key)
                .compact();
    }
}
