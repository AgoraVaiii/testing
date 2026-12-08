package com.clinic.api.dto;

import java.util.Map;

/** Request and queue item returned to the clinic dashboard. */
public record ClinicRequestView(
    String id,
    String externalRequestId,
    String patientId,
    String identifier,
    String visitorType,
    String name,
    String studentId,
    String course,
    String year,
    String department,
    String guestRelation,
    String serviceType,
    String concern,
    String details,
    String submittedAt,
    String remarks,
    Map<String, String> preConsultation) {}
