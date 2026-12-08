package com.clinic.api.dto;

import java.util.Map;

/** Patient booking request payload. */
public record BookingSubmission(
    String visitorType,
    String name,
    String studentId,
    String facultyId,
    String guestIdentifier,
    String course,
    String year,
    String department,
    String guestRelation,
    Boolean hasVisitedClinic,
    Map<String, String> firstVisitProfile,
    Map<String, String> healthAnswers,
    String emergencyName,
    String emergencyRelation,
    String emergencyAddress,
    String emergencyLandline,
    String emergencyMobile,
    String serviceType,
    String concern,
    String details) {}
