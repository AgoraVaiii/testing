package com.clinic.api.staff;

import com.clinic.api.repository.ClinicRepository;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the first administrator from ADMIN_USERNAME and ADMIN_INITIAL_PASSWORD when no active
 * ADMIN exists. Does nothing once an active administrator exists, so the variables can stay set
 * after first start.
 */
@Component
class AdminBootstrap implements ApplicationRunner {
  private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

  private final ClinicRepository repository;
  private final PasswordEncoder passwordEncoder;
  private final StaffAudit audit;
  private final String username;
  private final String initialPassword;

  AdminBootstrap(
      ClinicRepository repository,
      PasswordEncoder passwordEncoder,
      StaffAudit audit,
      @Value("${ADMIN_USERNAME:}") String username,
      @Value("${ADMIN_INITIAL_PASSWORD:}") String initialPassword) {
    this.repository = repository;
    this.passwordEncoder = passwordEncoder;
    this.audit = audit;
    this.username = StaffAuthService.normalizeUsername(username);
    this.initialPassword = initialPassword;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    Integer admins =
        repository.queryForObject(
            "SELECT count(*) FROM staff_users WHERE role = 'ADMIN' AND active", Integer.class);
    if (admins != null && admins > 0) return;

    if (username.isEmpty() || initialPassword == null || initialPassword.isEmpty()) {
      log.warn(
          "No active administrator exists and ADMIN_USERNAME / ADMIN_INITIAL_PASSWORD are not set. "
              + "No administrator was created; staff sign-in is unavailable until both are set and the API restarts.");
      return;
    }
    if (!StaffAccountService.USERNAME.matcher(username).matches()) {
      log.warn(
          "ADMIN_USERNAME must be 3 to 40 characters of a-z, 0-9, '.', '_' or '-'. No administrator was created.");
      return;
    }
    String invalid = StaffAuthService.validateNewPassword(initialPassword);
    if (invalid != null) {
      log.warn(
          "ADMIN_INITIAL_PASSWORD is not acceptable ({}). No administrator was created.", invalid);
      return;
    }
    Integer taken =
        repository.queryForObject(
            "SELECT count(*) FROM staff_users WHERE lower(username) = ?", Integer.class, username);
    if (taken != null && taken > 0) {
      log.warn(
          "ADMIN_USERNAME '{}' already belongs to a non-admin or deactivated account. No administrator was created.",
          username);
      return;
    }

    UUID id =
        repository.queryForObject(
            """
            INSERT INTO staff_users(username, display_name, password_hash, role, active, must_change_password)
            VALUES (?, 'Administrator', ?, 'ADMIN', TRUE, TRUE) RETURNING id
            """,
            UUID.class,
            username,
            passwordEncoder.encode(initialPassword));
    audit.record(
        id,
        "STAFF_ACCOUNT_CREATED",
        id,
        "Initial administrator " + username + " created from environment");
    log.info(
        "Created initial administrator '{}'. The password must be changed at first sign-in.",
        username);
  }
}
