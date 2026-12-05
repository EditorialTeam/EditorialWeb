package com.editorial.user.controller;

import com.editorial.user.dto.client.UploadFileResponse;
import com.editorial.user.dto.user.GetUserProfileResponse;
import com.editorial.user.dto.user.PatchProfileRequest;
import com.editorial.user.dto.user.PatchProfileResponse;
import com.editorial.user.service.profile.UserService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.util.Objects;

@RestController
@RequestMapping("/api/users")
public class UserController {
    private final UserService service;

    public UserController(UserService service) {
        this.service = service;
    }

    @GetMapping("/{accountId}")
    public ResponseEntity<GetUserProfileResponse> getPublicProfile(@PathVariable Long accountId) {
        return ResponseEntity.ok(service.getUserProfile(accountId));
    }

    @GetMapping("/me")
    public ResponseEntity<GetUserProfileResponse> getProfile(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(service.getUserProfile(Long.parseLong(Objects.requireNonNull(jwt.getSubject()))));
    }

    @PatchMapping("/me")
    public ResponseEntity<PatchProfileResponse> editProfile(@RequestBody PatchProfileRequest request,
                                                            @AuthenticationPrincipal Jwt jwt) {

        return ResponseEntity.ok(service.editUserProfile(Long.parseLong(Objects.requireNonNull(jwt.getSubject())), request));
    }

    @PostMapping(value = "/me/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UploadFileResponse> uploadAvatar(
            @RequestPart("file") MultipartFile file,
            @AuthenticationPrincipal Jwt jwt
            ) {
        return ResponseEntity.ok(service.uploadAvatar(Long.parseLong(jwt.getSubject()), file));
    }

    @GetMapping("/me/avatar")
    public ResponseEntity<byte[]> getAvatar(@AuthenticationPrincipal Jwt jwt) {
        ResponseEntity<byte[]> response = service.getAvatar(Long.parseLong(jwt.getSubject()));


        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePrivate())
                .contentType(Objects.requireNonNull(response.getHeaders().getContentType()))
                .body(response.getBody());
    }

}
