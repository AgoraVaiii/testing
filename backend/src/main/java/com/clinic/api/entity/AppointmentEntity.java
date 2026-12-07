package com.clinic.api.entity;

import java.util.UUID;

/** Relational appointments row shape; this workflow does not require a scheduled time. */
public record AppointmentEntity(UUID id, UUID requestId, String status, String remarks) {}
