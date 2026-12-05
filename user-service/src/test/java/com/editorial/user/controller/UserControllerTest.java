package com.editorial.user.controller;

import com.editorial.user.configuration.SecurityConfig;
import com.editorial.user.dto.user.GetUserProfileResponse;
import com.editorial.user.exception.UserNotFoundException;
import com.editorial.user.service.profile.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(UserController.class)
@Import({SecurityConfig.class, UserControllerTest.TestSecurityConfig.class})
class UserControllerTest {
    @TestConfiguration(proxyBeanMethods = false)
    @EnableWebSecurity
    static class TestSecurityConfig {}

    @Autowired MockMvc mockMvc;
    @MockitoBean UserService service;
    @MockitoBean JwtDecoder jwtDecoder;

    @Test
    void shouldReturnPublicProfileWithoutAuthentication() throws Exception {
        when(service.getUserProfile(7L)).thenReturn(new GetUserProfileResponse(
                "ivan", "Иван", Instant.parse("2026-12-01T12:00:00Z"), 7L, "Writer", null));

        mockMvc.perform(get("/api/users/7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(7))
                .andExpect(jsonPath("$.username").value("ivan"))
                .andExpect(jsonPath("$.profileDescription").value("Writer"));
    }

    @Test
    void shouldReturn404ForMissingPublicProfile() throws Exception {
        when(service.getUserProfile(999L)).thenThrow(new UserNotFoundException());

        mockMvc.perform(get("/api/users/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
    }

    @Test
    void shouldKeepPersonalAndAdminProfilesProtected() throws Exception {
        mockMvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/users/me/avatar"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/users"))
                .andExpect(status().isUnauthorized());
    }
}
