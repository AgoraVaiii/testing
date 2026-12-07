package com.clinic.api.entity;

import java.util.UUID;

/** JDBC persistence model for patient health-profile rows. */
public record PatientHealthProfileEntity(
    UUID patientId,
    String medicalHistory,
    String maintenanceMedications,
    String hospitalizationHistory,
    String immunization) {}
