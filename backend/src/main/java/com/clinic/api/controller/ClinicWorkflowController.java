package com.clinic.api.controller;

import com.clinic.api.dto.*;
import com.clinic.api.service.ClinicWorkflowService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** HTTP adapter for clinician, doctor, and dentist workflow operations. */
@RestController
@RequestMapping("/api/demo/clinic-requests")
public class ClinicWorkflowController {
  private final ClinicWorkflowService service;

  public ClinicWorkflowController(ClinicWorkflowService service) {
    this.service = service;
  }

  @GetMapping
  public Map<String, List<ClinicRequestView>> getQueue() {
    return service.getQueue();
  }

  @PostMapping("/{id}/accept")
  public ResponseEntity<?> accept(
      @PathVariable UUID id, @RequestBody(required = false) Map<String, String> body) {
    return toResponse(service.accept(id, body));
  }

  @PostMapping("/{id}/decline")
  public ResponseEntity<?> decline(@PathVariable UUID id, @RequestBody Map<String, String> body) {
    return toResponse(service.decline(id, body));
  }

  @PostMapping("/{id}/cancel")
  public ResponseEntity<?> cancel(@PathVariable UUID id, @RequestBody Map<String, String> body) {
    return toResponse(service.cancel(id, body));
  }

  @PostMapping("/{id}/complete-intake")
  public ResponseEntity<?> completeIntake(
      @PathVariable UUID id, @RequestBody Map<String, String> body) {
    return toResponse(service.completeIntake(id, body));
  }

  @GetMapping("/specialist-queue")
  public ResponseEntity<?> specialistQueue(@RequestParam String role) {
    return toResponse(service.specialistQueue(role));
  }

  @PostMapping("/specialist-queue/{visitId}/complete-doctor")
  public ResponseEntity<?> completeDoctor(
      @PathVariable UUID visitId, @RequestBody Map<String, String> body) {
    return toResponse(service.completeDoctor(visitId, body));
  }

  @PostMapping("/specialist-queue/{visitId}/complete-dentist")
  public ResponseEntity<?> completeDentist(
      @PathVariable UUID visitId, @RequestBody Map<String, Object> body) {
    return toResponse(service.completeDentist(visitId, body));
  }

  private static ResponseEntity<?> toResponse(com.clinic.api.service.ServiceResult<?> result) {
    return ResponseEntity.status(result.status()).body(result.body());
  }
}
