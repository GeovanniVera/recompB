package com.geovanni.miscalorias.catalog.web;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.geovanni.miscalorias.auth.security.JwtService.AuthenticatedUser;
import com.geovanni.miscalorias.catalog.service.RecipeService;
import com.geovanni.miscalorias.catalog.web.dto.CreateRecipeRequest;
import com.geovanni.miscalorias.catalog.web.dto.RecipeDetailResponse;
import com.geovanni.miscalorias.catalog.web.dto.RecipeResponse;
import com.geovanni.miscalorias.catalog.web.dto.UpdateRecipeRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/recipes")
@Tag(name = "Recipes", description = "Composed recipes with frozen ingredient snapshots")
public class RecipeController {

    private final RecipeService service;

    public RecipeController(RecipeService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a recipe from visible foods and their usable units")
    public RecipeDetailResponse create(@AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody CreateRecipeRequest request) {
        return service.createRecipe(principal.id(), request);
    }

    @GetMapping
    @Operation(summary = "List the current user's active recipes")
    public List<RecipeResponse> list(@AuthenticationPrincipal AuthenticatedUser principal) {
        return service.getUserRecipes(principal.id());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one owned recipe with its frozen items")
    public RecipeDetailResponse detail(@AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable Long id) {
        return service.getRecipeDetail(principal.id(), id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Replace the composition of an owned active recipe")
    public RecipeDetailResponse update(@AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable Long id, @Valid @RequestBody UpdateRecipeRequest request) {
        return service.updateRecipe(principal.id(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Archive an owned recipe")
    public void archive(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable Long id) {
        service.archiveRecipe(principal.id(), id);
    }
}
