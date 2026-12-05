package com.editorial.user.controller;

import com.editorial.user.dto.user.GetUserProfileResponse;
import com.editorial.user.dto.user.PatchProfileRequest;
import com.editorial.user.dto.user.PatchProfileResponse;
import com.editorial.user.service.profile.UserService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController {
    private final UserService service;
    public AdminUserController(UserService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<Page<GetUserProfileResponse>> getProfiles(
            @Min(0) @RequestParam(name="page", defaultValue = "0") int page,
            @Min(1) @Max(100) @RequestParam(name="size", defaultValue = "20") int size
    ) {
        Pageable request = PageRequest.of(page, size,
                Sort.by("id").ascending());

        return ResponseEntity.ok(service.getProfiles(request));
    }

    @PatchMapping("/{accountId}")
    public ResponseEntity<PatchProfileResponse> editProfile(@PathVariable long accountId, @RequestBody PatchProfileRequest request) {
        return ResponseEntity.ok(service.editUserProfile(accountId, request));
    }
}
