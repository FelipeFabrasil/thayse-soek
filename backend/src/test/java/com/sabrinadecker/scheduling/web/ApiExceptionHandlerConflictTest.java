package com.sabrinadecker.scheduling.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class ApiExceptionHandlerConflictTest {

    @Test
    void uniqueViolationKeepsDuplicateMessage() {
        DataIntegrityViolationException ex =
                new DataIntegrityViolationException(
                        "could not execute statement",
                        new RuntimeException(
                                "ERROR: duplicate key value violates unique constraint \"uk_services_name\""));

        assertThat(ApiExceptionHandler.conflictMessage(ex))
                .isEqualTo("Já existe um registro com estes dados");
    }

    @Test
    void foreignKeyViolationUsesInUseMessage() {
        DataIntegrityViolationException ex =
                new DataIntegrityViolationException(
                        "could not execute statement",
                        new RuntimeException(
                                "ERROR: update or delete on table \"clients\" violates foreign key"
                                        + " constraint \"fk_appointments_client\""
                                        + " Detail: Key (id)=(1) is still referenced from table"
                                        + " \"appointments\"."));

        assertThat(ApiExceptionHandler.conflictMessage(ex))
                .isEqualTo("Registro em uso e não pode ser excluído");
    }

    @Test
    void h2ReferentialIntegrityUsesInUseMessage() {
        DataIntegrityViolationException ex =
                new DataIntegrityViolationException(
                        "could not execute statement",
                        new RuntimeException(
                                "Referential integrity constraint violation:"
                                        + " PUBLIC.APPOINTMENTS FOREIGN KEY(CLIENT_ID)"
                                        + " REFERENCES PUBLIC.CLIENTS(ID)"));

        assertThat(ApiExceptionHandler.conflictMessage(ex))
                .isEqualTo("Registro em uso e não pode ser excluído");
    }
}
