package com.sabrinadecker.scheduling.config;

import com.sabrinadecker.scheduling.domain.OwnerUser;
import com.sabrinadecker.scheduling.domain.ServiceOffering;
import com.sabrinadecker.scheduling.repository.OwnerUserRepository;
import com.sabrinadecker.scheduling.repository.ServiceOfferingRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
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

    /**
     * Optional legacy lookup only (old rows keyed by email). Not used for login.
     * Schema still requires a unique non-null email column — filled with a placeholder.
     */
    @Value("${app.owner.email:}")
    private String ownerEmail;

    /**
     * Local/dev only: when set, the owner is seeded with a bcrypt hash of this value so you can
     * log in with username+password. Leave empty in production — first access uses
     * {@code OWNER_INVITE_CODE}.
     */
    @Value("${app.owner.password:}")
    private String ownerPassword;

    @Value("${app.owner.name}")
    private String ownerName;

    /** Second admin (developer). Blank skips the extra user. */
    @Value("${app.owner.dev-username:}")
    private String devUsername;

    @Value("${app.owner.dev-name:}")
    private String devName;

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
     * Owner login is username + password only. Email is a schema placeholder (NOT NULL UNIQUE),
     * never a login field. With {@code OWNER_PASSWORD} set (local), seeds a hashed password;
     * otherwise first access uses {@code OWNER_INVITE_CODE}.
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
            if (owner.getEmail() == null || owner.getEmail().isBlank()) {
                owner.setEmail(uniquePlaceholderEmail(username, owner.getId()));
                changed = true;
            }
            // Local only: apply OWNER_PASSWORD when the row still needs first-access setup.
            if (owner.needsPasswordSetup() && hasLocalSeedPassword()) {
                owner.setPasswordHash(passwordEncoder.encode(ownerPassword));
                owner.setMustChangePassword(false);
                changed = true;
                log.info("Owner local test password applied (hashed) for {}", username);
            }
            if (changed) {
                ownerUserRepository.save(owner);
            }
            return;
        }

        OwnerUser owner = new OwnerUser();
        owner.setUsername(username);
        owner.setEmail(uniquePlaceholderEmail(username, null));
        owner.setName(ownerName);
        if (hasLocalSeedPassword()) {
            owner.setPasswordHash(passwordEncoder.encode(ownerPassword));
            owner.setMustChangePassword(false);
            ownerUserRepository.save(owner);
            log.info("Owner account seeded with local test password (hashed): {}", username);
        } else {
            owner.setPasswordHash(null);
            owner.setMustChangePassword(true);
            ownerUserRepository.save(owner);
            log.info(
                    "Owner account seeded without password (first access with invite): {}", username);
        }
    }

    /**
     * Extra admin for the developer. Idempotent: never updates password_hash /
     * must_change_password of an existing user. Blank {@code DEV_USERNAME} skips.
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

        String email = placeholderEmail(username);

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
                String placeholder = uniquePlaceholderEmail(username, user.getId());
                user.setEmail(placeholder);
                changed = true;
            }
            if (changed) {
                ownerUserRepository.save(user);
            }
            return;
        }

        if (ownerUserRepository.existsByEmailIgnoreCase(email)) {
            log.error(
                    "Placeholder email {} already used by another owner_users row; skipping extra admin seed",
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

    private boolean hasLocalSeedPassword() {
        return ownerPassword != null && !ownerPassword.isBlank();
    }

    /**
     * Synthetic unique value for the legacy NOT NULL UNIQUE email column. Not a mailbox and not
     * used for authentication.
     */
    private String uniquePlaceholderEmail(String username, Long existingId) {
        String base = placeholderEmail(username);
        if (!ownerUserRepository.existsByEmailIgnoreCase(base)) {
            return base;
        }
        Optional<OwnerUser> holder = ownerUserRepository.findByEmailIgnoreCase(base);
        if (holder.isPresent()
                && existingId != null
                && holder.get().getId().equals(existingId)) {
            return base;
        }
        String suffix = existingId != null ? String.valueOf(existingId) : "x";
        return placeholderEmail(username + "-" + suffix);
    }

    static String placeholderEmail(String username) {
        String slug = normalizeUsername(username)
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (slug.isBlank()) {
            slug = "owner";
        }
        return slug + "@users.local";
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
