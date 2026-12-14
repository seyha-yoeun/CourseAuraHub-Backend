package com.course_aura_hub.auth.controller;

import com.course_aura_hub.auth.dto.LanguageRequest;
import com.course_aura_hub.auth.dto.UserResponse;
import com.course_aura_hub.auth.facade.AuthFacade;
import com.course_aura_hub.common.dto.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me/language")
@RequiredArgsConstructor
@Tag(name = "Language", description = "The language of the caller's emails and notifications")
public class LanguageController {

    private final AuthFacade authFacade;

    @PutMapping
    @Operation(summary = "Set my language",
            description = "en or km. Emails and notifications from now on are written in it; ones already sent stay as they are.")
    public ResponseEntity<ApiResponse<UserResponse>> update(
            @Valid @RequestBody LanguageRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ApiResponse.success("Language saved",
                authFacade.updateLanguage(authentication.getName(), request.language())));
    }
}
