package com.geovanni.miscalorias.analytics.web;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.geovanni.miscalorias.analytics.service.EvaluationService;
import com.geovanni.miscalorias.analytics.web.dto.DecideEvaluationRequest;
import com.geovanni.miscalorias.analytics.web.dto.EvaluationResponse;
import com.geovanni.miscalorias.analytics.web.dto.RunEvaluationRequest;
import com.geovanni.miscalorias.auth.security.JwtService.AuthenticatedUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/evaluations")
@Tag(name = "Evaluations", description = "Fortnightly nutrition evaluations and their decisions")
public class EvaluationController {

    private final EvaluationService evaluationService;

    public EvaluationController(EvaluationService evaluationService) {
        this.evaluationService = evaluationService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Run an evaluation for the 14-day window ending on the requested date")
    public EvaluationResponse run(@AuthenticationPrincipal AuthenticatedUser principal,
            @RequestBody(required = false) RunEvaluationRequest request) {
        return EvaluationResponse.of(evaluationService.runEvaluation(
                principal.id(), request == null ? null : request.evaluatedOn()));
    }

    @GetMapping
    @Operation(summary = "Evaluation history, newest first")
    public List<EvaluationResponse> list(@AuthenticationPrincipal AuthenticatedUser principal) {
        return evaluationService.getEvaluations(principal.id()).stream()
                .map(EvaluationResponse::of)
                .toList();
    }

    @PostMapping("/{id}/decision")
    @Operation(summary = "Accept or reject a proposed adjustment")
    public EvaluationResponse decide(@AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable Long id,
            @Valid @RequestBody DecideEvaluationRequest request) {
        return EvaluationResponse.of(evaluationService.decideEvaluation(
                principal.id(), id, request.decision(), request.note()));
    }
}
