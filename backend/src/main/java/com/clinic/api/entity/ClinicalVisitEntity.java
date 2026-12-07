package com.clinic.api.entity;

import java.util.UUID;

/** Relational clinical_visits row shape. */
public record ClinicalVisitEntity(
    UUID id,
    UUID appointmentId,
    UUID patientId,
    String serviceType,
    String status,
    String routedTo,
    Integer systolicBp,
    Integer diastolicBp,
    Integer pulseRate,
    Integer respiratoryRate,
    String diagnosis,
    String treatment,
    String clinicalNotes,
    String dataOrigin) {}
