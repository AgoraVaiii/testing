package com.clinic.api.controller;

import com.clinic.api.dto.*;
import com.clinic.api.service.BookingService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** HTTP adapter for public booking and referral-status operations. */
@RestController
@RequestMapping("/api/demo/requests")
public class BookingController {
  private final BookingService service;

  public BookingController(BookingService service) {
    this.service = service;
  }

  @PostMapping
  public ResponseEntity<?> submit(@RequestBody BookingSubmission input) {
    return toResponse(service.submit(input));
  }

  @GetMapping("/{code}")
  public ResponseEntity<ReferralStatusView> status(@PathVariable String code) {
    return ResponseEntity.of(service.status(code));
  }

  private static ResponseEntity<?> toResponse(com.clinic.api.service.ServiceResult<?> result) {
    return ResponseEntity.status(result.status()).body(result.body());
  }
}
