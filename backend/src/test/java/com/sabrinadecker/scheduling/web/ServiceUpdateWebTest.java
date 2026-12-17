package com.sabrinadecker.scheduling.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sabrinadecker.scheduling.domain.OwnerUser;
import com.sabrinadecker.scheduling.domain.ServiceOffering;
import com.sabrinadecker.scheduling.repository.OwnerUserRepository;
import com.sabrinadecker.scheduling.repository.ServiceOfferingRepository;
import com.sabrinadecker.scheduling.security.JwtService;
import com.sabrinadecker.scheduling.service.AuthService;
import com.sabrinadecker.scheduling.web.dto.ServiceRequest;
import com.sabrinadecker.scheduling.web.dto.SetupPasswordRequest;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ServiceUpdateWebTest {

    private static final String OWNER_USERNAME = "Test Owner";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AuthService authService;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private OwnerUserRepository ownerUserRepository;

    @Autowired
    private ServiceOfferingRepository serviceOfferingRepository;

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
    void duplicateNameOnUpdateReturnsConflictNotUnauthorized() throws Exception {
        ServiceOffering first = serviceOfferingRepository
                .findByNameIgnoreCase("Aplicação Volume Brasileiro Marrom")
                .orElseGet(() -> {
                    ServiceOffering created = new ServiceOffering();
                    created.setName("Aplicação Volume Brasileiro Marrom");
                    created.setDescription("oficial");
                    created.setDurationMinutes(120);
                    created.setPrice(new BigDecimal("140.00"));
                    created.setActive(true);
                    return serviceOfferingRepository.save(created);
                });

        ServiceOffering typo = serviceOfferingRepository
                .findByNameIgnoreCase("Aplicação Volume Brasileiro Marron")
                .orElseGet(() -> {
                    ServiceOffering created = new ServiceOffering();
                    created.setName("Aplicação Volume Brasileiro Marron");
                    created.setDescription("typo");
                    created.setDurationMinutes(120);
                    created.setPrice(new BigDecimal("140.00"));
                    created.setActive(true);
                    return serviceOfferingRepository.save(created);
                });

        ServiceRequest body = new ServiceRequest(
                first.getName(),
                "tentativa de corrigir Marron→Marrom",
                120,
                new BigDecimal("140.00"),
                true);

        mockMvc.perform(
                        put("/api/services/" + typo.getId())
                                .header("Authorization", "Bearer " + issueFreshToken())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Já existe um serviço com este nome"));
    }

    private String issueFreshToken() {
        OwnerUser owner =
                ownerUserRepository.findByUsernameIgnoreCase(OWNER_USERNAME).orElseThrow();
        return jwtService.generateToken(owner.getUsername(), owner.getId());
    }
}
