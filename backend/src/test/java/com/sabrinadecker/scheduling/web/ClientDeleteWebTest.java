package com.sabrinadecker.scheduling.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sabrinadecker.scheduling.domain.OwnerUser;
import com.sabrinadecker.scheduling.repository.AppointmentRepository;
import com.sabrinadecker.scheduling.repository.OwnerUserRepository;
import com.sabrinadecker.scheduling.security.JwtService;
import com.sabrinadecker.scheduling.service.AppointmentService;
import com.sabrinadecker.scheduling.service.AuthService;
import com.sabrinadecker.scheduling.service.ClientService;
import com.sabrinadecker.scheduling.service.ServiceOfferingService;
import com.sabrinadecker.scheduling.web.dto.AppointmentRequest;
import com.sabrinadecker.scheduling.web.dto.ClientRequest;
import com.sabrinadecker.scheduling.web.dto.ClientResponse;
import com.sabrinadecker.scheduling.web.dto.ServiceResponse;
import com.sabrinadecker.scheduling.web.dto.SetupPasswordRequest;
import java.time.LocalDateTime;
import java.util.List;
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
class ClientDeleteWebTest {

    private static final String OWNER_USERNAME = "Test Owner";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private OwnerUserRepository ownerUserRepository;

    @Autowired
    private ClientService clientService;

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private AppointmentRepository appointmentRepository;

    @Autowired
    private ServiceOfferingService serviceOfferingService;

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
    void deleteClientWithoutAppointmentsSucceeds() throws Exception {
        ClientResponse client =
                clientService.create(new ClientRequest("Sem Agenda", "11988880001", null, null));

        mockMvc.perform(
                        delete("/api/clients/" + client.id())
                                .header("Authorization", "Bearer " + issueFreshToken()))
                .andExpect(status().isNoContent());
    }

    @Test
    void deleteClientWithAppointmentsCascadesAndRemovesClient() throws Exception {
        ClientResponse client =
                clientService.create(new ClientRequest("Com Agenda", "11988880002", null, null));
        List<ServiceResponse> services = serviceOfferingService.list();
        Long serviceId = services.get(0).id();
        appointmentService.create(
                new AppointmentRequest(
                        client.id(), serviceId, LocalDateTime.of(2031, 1, 15, 10, 0), null));
        appointmentService.create(
                new AppointmentRequest(
                        client.id(), serviceId, LocalDateTime.of(2031, 1, 16, 10, 0), null));

        mockMvc.perform(
                        delete("/api/clients/" + client.id())
                                .header("Authorization", "Bearer " + issueFreshToken()))
                .andExpect(status().isNoContent());

        assertThat(appointmentRepository.existsByClientId(client.id())).isFalse();
        mockMvc.perform(
                        delete("/api/clients/" + client.id())
                                .header("Authorization", "Bearer " + issueFreshToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteClientWithCancelledAppointmentAlsoCascades() throws Exception {
        ClientResponse client =
                clientService.create(new ClientRequest("Cancelada", "11988880003", null, null));
        List<ServiceResponse> services = serviceOfferingService.list();
        Long serviceId = services.get(0).id();
        var created =
                appointmentService.create(
                        new AppointmentRequest(
                                client.id(),
                                serviceId,
                                LocalDateTime.of(2031, 2, 15, 10, 0),
                                null));
        appointmentService.cancel(created.id());

        mockMvc.perform(
                        delete("/api/clients/" + client.id())
                                .header("Authorization", "Bearer " + issueFreshToken()))
                .andExpect(status().isNoContent());

        assertThat(appointmentRepository.existsByClientId(client.id())).isFalse();
    }

    private String issueFreshToken() {
        OwnerUser owner =
                ownerUserRepository.findByUsernameIgnoreCase(OWNER_USERNAME).orElseThrow();
        return jwtService.generateToken(owner.getUsername(), owner.getId());
    }
}
