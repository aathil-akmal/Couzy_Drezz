package com.couzydrezz.user.controller;

import com.couzydrezz.common.api.ProblemResponse;
import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.security.AuthenticatedUser;
import com.couzydrezz.user.api.UserAccountService;
import com.couzydrezz.user.api.UserCredentials;
import com.couzydrezz.user.dto.ProfileResponse;
import com.couzydrezz.user.dto.UpdateProfileRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Customer profile endpoints (Section 7.3); always scoped to the authenticated principal. */
@RestController
@RequestMapping("/api/v1/account/profile")
@Tag(name = "Account", description = "Customer profile and password")
public class ProfileController {

    private final UserAccountService userAccountService;

    public ProfileController(UserAccountService userAccountService) {
        this.userAccountService = userAccountService;
    }

    @GetMapping
    @Operation(summary = "Return the current user's profile")
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Current user's profile"),
        @ApiResponse(
                responseCode = "401",
                description = "INVALID_TOKEN or TOKEN_EXPIRED",
                content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class)))
    })
    public ProfileResponse getProfile(@AuthenticationPrincipal AuthenticatedUser principal) {
        return ProfileResponse.from(requireUser(principal.userId()));
    }

    @PatchMapping
    @Operation(summary = "Update the current user's name and phone")
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Updated profile"),
        @ApiResponse(
                responseCode = "400",
                description = "VALIDATION_FAILED",
                content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class))),
        @ApiResponse(
                responseCode = "401",
                description = "INVALID_TOKEN or TOKEN_EXPIRED",
                content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class)))
    })
    public ProfileResponse updateProfile(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody UpdateProfileRequest request) {
        UserCredentials updated = userAccountService.updateProfile(
                principal.userId(), request.firstName(), request.lastName(), request.phone());
        return ProfileResponse.from(updated);
    }

    private UserCredentials requireUser(long userId) {
        return userAccountService
                .findById(userId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Resource not found",
                        "The requested resource does not exist."));
    }
}
