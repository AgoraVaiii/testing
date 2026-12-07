package com.clinic.api.staff;

import com.clinic.api.repository.ClinicRepository;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Writes staff-account events to audit_logs. Summaries never contain passwords or tokens. */
@Component
class StaffAudit {
  private final ClinicRepository repository;

  StaffAudit(ClinicRepository repository) {
    this.repository = repository;
  }

  void record(UUID actorId, String action, UUID staffUserId, String summary) {
    repository.update(
        "INSERT INTO audit_logs(actor_id, action, entity_type, entity_id, summary) VALUES (?, ?, 'STAFF_USER', ?, ?)",
        actorId,
        action,
        staffUserId,
        summary);
  }
}
