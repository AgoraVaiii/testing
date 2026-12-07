package com.clinic.api.controller;

import com.clinic.api.dto.*;
import com.clinic.api.service.MedicalRecordService;
import java.util.List;
import org.springframework.web.bind.annotation.*;

/** HTTP adapter for persisted medical-record reads. */
@RestController
@RequestMapping("/api/demo")
public class MedicalRecordController {
  private final MedicalRecordService service;

  public MedicalRecordController(MedicalRecordService service) {
    this.service = service;
  }

  @GetMapping("/medical-records")
  public List<MedicalRecordView> getMedicalRecords() {
    return service.getMedicalRecords();
  }
}
