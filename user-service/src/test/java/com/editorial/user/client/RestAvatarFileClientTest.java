package com.editorial.user.client;

import com.editorial.user.controller.UserController;
import com.editorial.user.exception.FileNotUploadedException;
import com.editorial.user.exception.GlobalExceptionHandler;
import com.editorial.user.model.User;
import com.editorial.user.repository.OutboxEventsRepository;
import com.editorial.user.repository.UserRepository;
import com.editorial.user.service.profile.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class RestAvatarFileClientTest {
    MockRestServiceServer server;
    RestAvatarFileClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://file-service");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new RestAvatarFileClient(builder.build());
    }

    @Test
    void shouldReturnAvatarBytesAndContentType() {
        byte[] image = {1, 2, 3};
        server.expect(requestTo("http://file-service/api/internal/files?key=avatar-key"))
                .andRespond(withSuccess(image, MediaType.IMAGE_PNG));

        var response = client.getAvatar("avatar-key");

        assertArrayEquals(image, response.getBody());
        assertEquals(MediaType.IMAGE_PNG, response.getHeaders().getContentType());
        server.verify();
    }

    @ParameterizedTest
    @ValueSource(ints = {404, 500, 503})
    void shouldThrowDomainExceptionWhenFileServiceFails(int status) {
        server.expect(requestTo("http://file-service/api/internal/files?key=avatar-key"))
                .andRespond(withStatus(HttpStatus.valueOf(status)));

        assertThrows(FileNotUploadedException.class, () -> client.getAvatar("avatar-key"));

        server.verify();
    }

    @Test
    void shouldExposeStructuredErrorWhenAvatarRetrievalFails() throws Exception {
        server.expect(requestTo("http://file-service/api/internal/files?key=avatar-key"))
                .andRespond(withServerError());
        UserRepository repository = mock(UserRepository.class);
        User profile = new User(7L, "user", "User");
        profile.setAvatarObjectKey("avatar-key");
        when(repository.findByAccountId(7L)).thenReturn(Optional.of(profile));
        UserService service = new UserService(repository, mock(OutboxEventsRepository.class), mock(ObjectMapper.class), client);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new UserController(service))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "RS256").subject("7").build();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(jwt, null, List.of()));
        try {
            mvc.perform(get("/api/users/me/avatar"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("UPLOAD_ERROR"))
                .andExpect(jsonPath("$.message").isNotEmpty());
        } finally {
            SecurityContextHolder.clearContext();
        }
        server.verify();
    }
}
