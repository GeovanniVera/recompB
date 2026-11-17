package com.geovanni.miscalorias.profile.web;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.geovanni.miscalorias.auth.security.JwtService.AuthenticatedUser;
import com.geovanni.miscalorias.profile.service.ActivityProfileService;
import com.geovanni.miscalorias.profile.web.dto.ActivityProfileRequest;
import com.geovanni.miscalorias.profile.web.dto.ActivityProfileResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/activity-profile")
@Tag(name = "Activity profile", description = "Versioned daily activity and training description")
public class ActivityProfileController {

    private final ActivityProfileService activityProfileService;

    public ActivityProfileController(ActivityProfileService activityProfileService) {
        this.activityProfileService = activityProfileService;
    }

    @GetMapping
    @Operation(summary = "Current activity profile")
    public ActivityProfileResponse getCurrent(@AuthenticationPrincipal AuthenticatedUser principal) {
        return activityProfileService.getCurrent(principal.id());
    }

    @PutMapping
    @Operation(summary = "Close the current activity row and append a new one")
    public ActivityProfileResponse update(@AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody ActivityProfileRequest request) {
        return activityProfileService.update(principal.id(), request);
    }
}
