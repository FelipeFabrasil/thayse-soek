package com.sabrinadecker.scheduling.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Hibernate {@code ddl-auto=update} does not drop NOT NULL on existing columns. Duration on the
 * service is now optional, so existing H2/Postgres databases need the constraint relaxed.
 */
@Component
@Order(0)
public class ServiceDurationSchemaPatch implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(ServiceDurationSchemaPatch.class);

    private final JdbcTemplate jdbcTemplate;

    public ServiceDurationSchemaPatch(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(String... args) {
        if (tryAlter("ALTER TABLE services ALTER COLUMN duration_minutes DROP NOT NULL")) {
            return;
        }
        if (tryAlter("ALTER TABLE services ALTER COLUMN duration_minutes SET NULL")) {
            return;
        }
        log.debug("services.duration_minutes already nullable or alter skipped");
    }

    private boolean tryAlter(String sql) {
        try {
            jdbcTemplate.execute(sql);
            log.info("Relaxed NOT NULL on services.duration_minutes");
            return true;
        } catch (Exception ex) {
            log.debug("Schema patch skipped ({}): {}", sql, ex.getMessage());
            return false;
        }
    }
}
