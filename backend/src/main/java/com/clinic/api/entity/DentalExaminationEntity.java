package com.clinic.api.entity;

import java.util.UUID;

/** Relational dental_examinations row shape. */
public record DentalExaminationEntity(UUID id, UUID visitId, String remarks, String dataOrigin) {}
