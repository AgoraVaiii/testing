package com.clinic.api.dto;

import java.math.BigDecimal;

/** API view of a persisted clinic visit. */
public record MedicalRecordView(
    String id,
    String studentId,
    String name,
    String course,
    String year,
    String date,
    String time,
    String bp,
    String temperature,
    String height,
    String weight,
    String purpose,
    String service
) {}

