package com.enalab.igreja.auth.infrastructure.repository;

import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;

final class DatabaseConstraints {
    private DatabaseConstraints() {}

    static boolean isDuplicate(DataIntegrityViolationException exception) {
        return exception.getMostSpecificCause() instanceof SQLException sql
                && (sql.getErrorCode() == 1062 || "23505".equals(sql.getSQLState()));
    }
}
