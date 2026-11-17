package com.geovanni.miscalorias.nutritionplan.web;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.geovanni.miscalorias.auth.security.JwtService.AuthenticatedUser;
import com.geovanni.miscalorias.nutritionplan.service.NutritionPlanService;
import com.geovanni.miscalorias.nutritionplan.web.dto.ConfirmPlanRequest;
import com.geovanni.miscalorias.nutritionplan.web.dto.CreatePlanProposalRequest;
import com.geovanni.miscalorias.nutritionplan.web.dto.NutritionPlanResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/nutrition-plans")
@Tag(name = "Nutrition plans", description = "Versioned, immutable nutrition plans")
public class NutritionPlanController {

    private final NutritionPlanService nutritionPlanService;

    public NutritionPlanController(NutritionPlanService nutritionPlanService) {
        this.nutritionPlanService = nutritionPlanService;
    }

    @PostMapping("/proposals")
    @Operation(summary = "Create a DRAFT proposal from the engine, without activating it")
    public NutritionPlanResponse createProposal(@AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody(required = false) CreatePlanProposalRequest request) {
        return nutritionPlanService.createProposal(principal.id(),
                request == null ? emptyRequest() : request);
    }

    @PostMapping("/{id}/confirm")
    @Operation(summary = "Confirm a proposal: the current ACTIVE plan becomes SUPERSEDED")
    public NutritionPlanResponse confirm(@AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable Long id,
            @RequestBody(required = false) ConfirmPlanRequest request) {
        return nutritionPlanService.confirmProposal(principal.id(), id,
                request == null ? null : request.changeReason());
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Reject a draft proposal without touching the ACTIVE plan")
    public NutritionPlanResponse reject(@AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable Long id) {
        return nutritionPlanService.rejectProposal(principal.id(), id);
    }

    @GetMapping("/active")
    @Operation(summary = "Current ACTIVE plan")
    public NutritionPlanResponse getActive(@AuthenticationPrincipal AuthenticatedUser principal) {
        return nutritionPlanService.getActivePlan(principal.id());
    }

    @GetMapping("/history")
    @Operation(summary = "Every confirmed plan, newest version first")
    public List<NutritionPlanResponse> getHistory(@AuthenticationPrincipal AuthenticatedUser principal) {
        return nutritionPlanService.getPlanHistory(principal.id());
    }

    @GetMapping("/{id}")
    @Operation(summary = "One plan by id, including DRAFT and CANCELLED rows")
    public NutritionPlanResponse getPlan(@AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable Long id) {
        return nutritionPlanService.getPlan(principal.id(), id);
    }

    private static CreatePlanProposalRequest emptyRequest() {
        return new CreatePlanProposalRequest(null, null, null, null, null, null, null,
                null, null, null, null, null, null);
    }
}
