package com.clinic.api.entity;

import java.time.LocalDate;
import java.util.UUID;

/** Relational patient row shape used by the JDBC persistence layer. */
public record PatientEntity(
    UUID id,
    String visitorType,
    String identifier,
    String fullName,
    String course,
    String yearLevel,
    String department,
    String guestRelation,
    LocalDate birthDate,
    String sex,
    String address,
    String bloodType,
    String emergencyContactName,
    String emergencyContactRelation,
    String emergencyContactPhone,
    String dataOrigin) {}
