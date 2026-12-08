package com.clinic.api.dto;

public record BookingResult(
    String externalRequestId,
    String visitorType,
    String name,
    String patientId,
    String patientIdentifier,
    String serviceType,
    String concern,
    String status,
    String submittedAt) {}
