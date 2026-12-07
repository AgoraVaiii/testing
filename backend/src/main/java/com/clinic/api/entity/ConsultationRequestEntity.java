package com.clinic.api.entity;

import java.time.Instant;
import java.util.UUID;

/** Relational consultation_requests row shape. */
public record ConsultationRequestEntity(
    UUID id,
    String trackingCode,
    UUID patientId,
    String serviceType,
    String concern,
    String details,
    String status,
    String decisionReason,
    Instant submittedAt,
    Instant decidedAt,
    String dataOrigin) {}
