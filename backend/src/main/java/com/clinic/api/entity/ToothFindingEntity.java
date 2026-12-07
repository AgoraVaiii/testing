package com.clinic.api.entity;

import java.util.UUID;

/** Relational tooth_findings row shape using the chart's 1–32 numbering. */
public record ToothFindingEntity(UUID dentalExaminationId, int toothNumber,
        String finding, String surfaces, String notes) {}
