package com.sabrinadecker.scheduling.config;

import com.sabrinadecker.scheduling.domain.OwnerUser;
import com.sabrinadecker.scheduling.domain.ServiceOffering;
import com.sabrinadecker.scheduling.repository.OwnerUserRepository;
import com.sabrinadecker.scheduling.repository.ServiceOfferingRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    /** Legacy seed names replaced by the official price table. */
    private static final List<String> OUTDATED_SEED_NAMES = List.of(
            "Esmaltação em gel",
            "Alongamento F1 em gel",
            "Acrílico");

    private final OwnerUserRepository ownerUserRepository;
    private final ServiceOfferingRepository serviceOfferingRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.owner.username}")
    private String ownerUsername;

    /** Legacy lookup only — used to find rows created before username login. */
    @Value("${app.owner.email:}")
    private String ownerEmail;

    /** Legacy bootstrap only — first access uses invite code, not this password. */
    @Value("${app.owner.password:}")
    private String ownerPassword;

    @Value("${app.owner.name}")
    private String ownerName;

    /** Second admin (developer). Blank skips the extra user. */
    @Value("${app.owner.dev-username:}")
    private String devUsername;

    @Value("${app.owner.dev-name:}")
    private String devName;

    /** Placeholder unique email for volumes where {@code owner_users.email} is NOT NULL. */
    @Value("${app.owner.dev-email:dev@thayse-soek.local}")
    private String devEmail;

    public DataSeeder(
            OwnerUserRepository ownerUserRepository,
            ServiceOfferingRepository serviceOfferingRepository,
            PasswordEncoder passwordEncoder) {
        this.ownerUserRepository = ownerUserRepository;
        this.serviceOfferingRepository = serviceOfferingRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        seedOwner();
        try {
            seedDevOwner();
        } catch (Exception ex) {
            log.error(
                    "Failed to seed extra admin user {}; API will continue without that account",
                    normalizeUsername(devUsername),
                    ex);
        }
        seedServices();
    }

    /**
     * Owner (Thayse) — login by username ({@code OWNER_USERNAME}); first access uses
     * {@code OWNER_INVITE_CODE}. Existing rows that still have the legacy seed password are moved
     * to invite setup. Rows that only have a legacy e-mail get the username filled in.
     */
    private void seedOwner() {
        String username = normalizeUsername(ownerUsername);
        if (username.isBlank()) {
            throw new IllegalStateException("OWNER_USERNAME (app.owner.username) must be set");
        }

        Optional<OwnerUser> existing = ownerUserRepository.findByUsernameIgnoreCase(username);
        if (existing.isEmpty() && ownerEmail != null && !ownerEmail.isBlank()) {
            existing = ownerUserRepository.findByEmailIgnoreCase(ownerEmail.trim());
        }
        // Volumes with a single legacy owner row (email login, no username yet).
        if (existing.isEmpty()) {
            List<OwnerUser> all = ownerUserRepository.findAll();
            if (all.size() == 1 && (all.get(0).getUsername() == null || all.get(0).getUsername().isBlank())) {
                existing = Optional.of(all.get(0));
            }
        }

        if (existing.isPresent()) {
            OwnerUser owner = existing.get();
            boolean changed = false;
            if (owner.getUsername() == null || !username.equalsIgnoreCase(owner.getUsername())) {
                owner.setUsername(username);
                changed = true;
                log.info("Owner username set to: {}", username);
            }
            if (ownerName != null && !ownerName.equals(owner.getName())) {
                owner.setName(ownerName);
                changed = true;
                log.info("Owner name updated to: {}", ownerName);
            }
            // Legacy seed password → first-access invite setup (owner creates her own).
            if (owner.getPasswordHash() != null
                    && ownerPassword != null
                    && !ownerPassword.isBlank()
                    && passwordEncoder.matches(ownerPassword, owner.getPasswordHash())) {
                owner.setPasswordHash(null);
                owner.setMustChangePassword(true);
                changed = true;
                log.info(
                        "Seed password removed; {} must create a password with OWNER_INVITE_CODE",
                        username);
            }
            if (changed) {
                ownerUserRepository.save(owner);
            }
            return;
        }

        OwnerUser owner = new OwnerUser();
        owner.setUsername(username);
        owner.setEmail(resolveOwnerEmail());
        owner.setName(ownerName);
        owner.setPasswordHash(null);
        owner.setMustChangePassword(true);
        ownerUserRepository.save(owner);
        log.info(
                "Owner account seeded without password (first access with invite): {}", username);
    }

    /**
     * Extra admin for the developer to reproduce issues without using the owner's row.
     * Idempotent: never updates password_hash / must_change_password of an existing user.
     */
    private void seedDevOwner() {
        String username = normalizeUsername(devUsername);
        if (username.isBlank()) {
            return;
        }

        String owner = normalizeUsername(ownerUsername);
        if (!owner.isBlank() && username.equalsIgnoreCase(owner)) {
            log.warn("DEV_USERNAME equals OWNER_USERNAME; skipping extra admin seed");
            return;
        }

        String email = normalizeEmail(devEmail);
        if (email.isBlank()) {
            email = "dev@thayse-soek.local";
        }
        String ownerMail = normalizeEmail(ownerEmail);
        if (!ownerMail.isBlank() && email.equalsIgnoreCase(ownerMail)) {
            log.error("DEV_EMAIL equals OWNER_EMAIL; skipping extra admin seed");
            return;
        }

        Optional<OwnerUser> existing = ownerUserRepository.findByUsernameIgnoreCase(username);
        if (existing.isPresent()) {
            OwnerUser user = existing.get();
            boolean changed = false;
            String displayName =
                    (devName == null || devName.isBlank()) ? username : devName.trim();
            if (!displayName.equals(user.getName())) {
                user.setName(displayName);
                changed = true;
                log.info("Dev owner name updated to: {}", displayName);
            }
            if (user.getEmail() == null || user.getEmail().isBlank()) {
                if (ownerUserRepository.existsByEmailIgnoreCase(email)
                        && ownerUserRepository
                                .findByEmailIgnoreCase(email)
                                .map(found -> !found.getId().equals(user.getId()))
                                .orElse(false)) {
                    log.error(
                            "DEV_EMAIL {} already used by another owner; leaving {} without overwrite",
                            email,
                            username);
                } else {
                    user.setEmail(email);
                    changed = true;
                }
            }
            if (changed) {
                ownerUserRepository.save(user);
            }
            return;
        }

        if (ownerUserRepository.existsByEmailIgnoreCase(email)) {
            log.error(
                    "DEV_EMAIL {} already used by another owner_users row; skipping extra admin seed",
                    email);
            return;
        }

        OwnerUser user = new OwnerUser();
        user.setUsername(username);
        user.setEmail(email);
        user.setName((devName == null || devName.isBlank()) ? username : devName.trim());
        user.setPasswordHash(null);
        user.setMustChangePassword(true);
        ownerUserRepository.save(user);
        log.info(
                "Dev owner seeded without password (first access with invite): {}", username);
    }

    private String resolveOwnerEmail() {
        String email = normalizeEmail(ownerEmail);
        if (!email.isBlank()) {
            return email;
        }
        return "owner@thayse-soek.local";
    }

    private static String normalizeUsername(String username) {
        if (username == null) {
            return "";
        }
        return username.trim().replaceAll("\\s+", " ");
    }

    private static String normalizeEmail(String email) {
        if (email == null) {
            return "";
        }
        return email.trim();
    }

    private void seedServices() {
        // Official Sabrina Decker price table (tabela de valores).
        List<SeedService> defaults = List.of(
                new SeedService("Mão e Pé", "Manicure e pedicure", 90, "73.00"),
                new SeedService("Mão", "Manicure", 45, "35.00"),
                new SeedService("Pé", "Pedicure", 45, "38.00"),
                new SeedService(
                        "Esmaltação em gel na mão", "Esmaltação em gel nas unhas das mãos", 60, "80.00"),
                new SeedService(
                        "Esmaltação em gel no pé", "Esmaltação em gel nas unhas dos pés", 60, "75.00"),
                new SeedService(
                        "Blindagem + esmaltação em gel",
                        "Blindagem com esmaltação em gel",
                        75,
                        "80.00"),
                new SeedService("Spa dos pés", "Tratamento spa para os pés", 75, "90.00"),
                new SeedService("Somente cutícula", "Somente cutícula", 30, "25.00"),
                new SeedService("Somente esmaltar", "Somente esmaltação", 20, "25.00"),
                new SeedService(
                        "Alongamento molde F1 no gel",
                        "Alongamento com molde F1 em gel",
                        120,
                        "150.00"),
                new SeedService("Manutenção", "Manutenção de alongamento", 90, "100.00"));

        Set<String> officialNames =
                defaults.stream().map(s -> s.name().toLowerCase()).collect(Collectors.toSet());

        for (SeedService seed : defaults) {
            Optional<ServiceOffering> existing =
                    serviceOfferingRepository.findByNameIgnoreCase(seed.name());
            if (existing.isPresent()) {
                ServiceOffering service = existing.get();
                service.setDescription(seed.description());
                service.setDurationMinutes(seed.durationMinutes());
                service.setPrice(new BigDecimal(seed.price()));
                service.setActive(true);
                serviceOfferingRepository.save(service);
                log.info("Service updated from price table: {}", seed.name());
                continue;
            }
            ServiceOffering service = new ServiceOffering();
            service.setName(seed.name());
            service.setDescription(seed.description());
            service.setDurationMinutes(seed.durationMinutes());
            service.setPrice(new BigDecimal(seed.price()));
            service.setActive(true);
            serviceOfferingRepository.save(service);
            log.info("Service seeded: {}", seed.name());
        }

        for (String outdatedName : OUTDATED_SEED_NAMES) {
            if (officialNames.contains(outdatedName.toLowerCase())) {
                continue;
            }
            serviceOfferingRepository
                    .findByNameIgnoreCase(outdatedName)
                    .ifPresent(
                            service -> {
                                if (service.isActive()) {
                                    service.setActive(false);
                                    serviceOfferingRepository.save(service);
                                    log.info("Outdated seed service deactivated: {}", outdatedName);
                                }
                            });
        }
    }

    private record SeedService(String name, String description, int durationMinutes, String price) {}
}
