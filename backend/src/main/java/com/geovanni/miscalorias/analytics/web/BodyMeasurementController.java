package com.geovanni.miscalorias.analytics.web;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.geovanni.miscalorias.analytics.service.BodyMeasurementService;
import com.geovanni.miscalorias.analytics.web.dto.BodyMeasurementResponse;
import com.geovanni.miscalorias.analytics.web.dto.RecordBodyMeasurementRequest;
import com.geovanni.miscalorias.auth.security.JwtService.AuthenticatedUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/body-measurements")
@Tag(name = "Body measurements", description = "Daily weight and body composition history")
public class BodyMeasurementController {

    private final BodyMeasurementService bodyMeasurementService;

    public BodyMeasurementController(BodyMeasurementService bodyMeasurementService) {
        this.bodyMeasurementService = bodyMeasurementService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Record a measurement; an existing row for the date is consolidated")
    public BodyMeasurementResponse record(@AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody RecordBodyMeasurementRequest request) {
        return bodyMeasurementService.recordMeasurement(principal.id(), request);
    }

    @GetMapping
    @Operation(summary = "Measurement history, optionally filtered by an inclusive date range")
    public List<BodyMeasurementResponse> history(@AuthenticationPrincipal AuthenticatedUser principal,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return bodyMeasurementService.getMeasurementHistory(principal.id(), from, to);
    }

    @GetMapping("/latest")
    @Operation(summary = "Newest measurement by date")
    public BodyMeasurementResponse latest(@AuthenticationPrincipal AuthenticatedUser principal) {
        return bodyMeasurementService.getLatestMeasurement(principal.id());
    }
}
