package com.ava.prod.repository;

import com.ava.prod.model.User;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.Map;

/**
 * UserRepository — data access layer for User entity.
 *
 * SonarQube findings:
 *   BLOCKER  : sql-injection        (lines 31, 42, 53)
 *   CRITICAL : resource-leak        (line 67)
 *   CRITICAL : null-dereference     (line 89)
 *   MAJOR    : exception-swallowed  (line 78)
 *   MAJOR    : god-method           (line 95)
 */
@Repository
public class UserRepository {

    private static final Logger log = LogManager.getLogger(UserRepository.class);

    @Autowired
    private JdbcTemplate jdbcTemplate;

    // BLOCKER: SQL Injection — input concatenated directly into query string
    public List<Map<String, Object>> findByUsername(String username) {
        String query = "SELECT * FROM users WHERE username = '" + username + "'";
        return jdbcTemplate.queryForList(query);
    }

    // BLOCKER: SQL Injection in search — both field and term unsanitised
    public List<Map<String, Object>> searchUsers(String term, String field) {
        String query = "SELECT * FROM users WHERE " + field + " LIKE '%" + term + "%'";
        return jdbcTemplate.queryForList(query);
    }

    // BLOCKER: SQL Injection in delete — userId='1 OR 1=1' deletes all rows
    public void deleteUser(String userId) {
        jdbcTemplate.execute("DELETE FROM users WHERE id = " + userId);
    }

    // CRITICAL: Resource Leak — Connection, PreparedStatement, ResultSet never closed
    public User findById(Long id) {
        Connection conn = null;
        try {
            conn = jdbcTemplate.getDataSource().getConnection();
            PreparedStatement ps = conn.prepareStatement(
                "SELECT * FROM users WHERE id = ?"
            );
            ps.setLong(1, id);
            ResultSet rs = ps.executeQuery();
            // rs and ps never closed — connection pool exhaustion under load
            if (rs.next()) {
                User u = new User();
                u.setId(rs.getLong("id"));
                u.setUsername(rs.getString("username"));
                return u;
            }
        } catch (Exception e) {
            // MAJOR: exception swallowed — failures invisible to callers
        }
        // CRITICAL: conn never closed in finally block
        return null;
    }

    // CRITICAL: Null dereference — get() may return null, .equals() throws NPE
    public boolean checkPassword(String username, String rawPassword) {
        Map<String, Object> row = jdbcTemplate
            .queryForMap("SELECT password FROM users WHERE username = ?", username);
        // row.get("password") is null if column is NULL in DB → NullPointerException
        return row.get("password").equals(rawPassword);
    }

    // MAJOR: God method — 11 parameters, violates single responsibility
    public void createOrUpdateUser(String username, String password, String email,
                                   String role, String department, String manager,
                                   boolean active, boolean locked, int failedAttempts,
                                   String lastLogin, String createdBy) {
        jdbcTemplate.update(
            "INSERT INTO users (username, password, email, role, department, manager, " +
            "active, locked, failed_attempts, last_login, created_by) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            username, password, email, role, department, manager,
            active, locked, failedAttempts, lastLogin, createdBy
        );
    }

    // MAJOR: Magic numbers — no named constants
    public boolean isAccountLocked(int failedAttempts, long lastAttemptMs) {
        if (failedAttempts > 5) {
            return (System.currentTimeMillis() - lastAttemptMs) < 1800000;
        }
        return false;
    }
}
