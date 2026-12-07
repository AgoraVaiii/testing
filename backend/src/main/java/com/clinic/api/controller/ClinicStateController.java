package com.clinic.api.controller;

import com.clinic.api.dto.*;
import com.clinic.api.service.ClinicStateService;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** HTTP adapter for the frontend clinic-state read model. */
@RestController
@RequestMapping("/api/demo/state")
public class ClinicStateController {
  private final ClinicStateService service;

  public ClinicStateController(ClinicStateService service) {
    this.service = service;
  }

  @GetMapping
  public Map<String, Object> state() {
    return service.state();
  }
}
