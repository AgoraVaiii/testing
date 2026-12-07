package com.clinic.api.entity;

import java.time.Instant;
import java.util.UUID;

/** JDBC persistence model for audit-log rows. */
public record AuditLogEntity(
    Long id,
    UUID actorId,
    String action,
    String entityType,
    UUID entityId,
    String summary,
    Instant createdAt) {}
