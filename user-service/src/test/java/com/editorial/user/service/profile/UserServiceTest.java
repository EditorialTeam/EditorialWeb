package com.editorial.user.service.profile;

import com.editorial.user.client.RestAvatarFileClient;
import com.editorial.user.exception.AvatarNotFoundException;
import com.editorial.user.exception.UserNotFoundException;
import com.editorial.user.model.User;
import com.editorial.user.repository.OutboxEventsRepository;
import com.editorial.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.ObjectMapper;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {
    @Mock UserRepository repository;
    @Mock OutboxEventsRepository outboxRepository;
    @Mock ObjectMapper objectMapper;
    @Mock RestAvatarFileClient client;
    @InjectMocks UserService service;

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void shouldRejectMissingAvatarBeforeCallingFileService(String key) {
        findProfile(key);

        assertThrows(AvatarNotFoundException.class, () -> service.getAvatar(7L));

        verifyNoInteractions(client);
    }

    @Test
    void shouldRejectMissingProfile() {
        when(repository.findByAccountId(7L)).thenReturn(Optional.empty());

        assertThrows(UserNotFoundException.class, () -> service.getAvatar(7L));

        verifyNoInteractions(client);
    }

    @Test
    void shouldRejectNullResponseFromFileClient() {
        findProfile("avatar-key");
        when(client.getAvatar("avatar-key")).thenReturn(null);

        assertThrows(AvatarNotFoundException.class, () -> service.getAvatar(7L));
    }

    @Test
    void shouldRejectResponseWithoutImageBody() {
        findProfile("avatar-key");
        when(client.getAvatar("avatar-key")).thenReturn(ResponseEntity.ok().build());

        assertThrows(AvatarNotFoundException.class, () -> service.getAvatar(7L));
    }

    @Test
    void shouldReturnAvatarResponse() {
        findProfile("avatar-key");
        ResponseEntity<byte[]> response = ResponseEntity.ok(new byte[]{1, 2, 3});
        when(client.getAvatar("avatar-key")).thenReturn(response);

        assertSame(response, service.getAvatar(7L));
    }

    private void findProfile(String key) {
        User profile = new User(7L, "user", "User");
        profile.setAvatarObjectKey(key);
        when(repository.findByAccountId(7L)).thenReturn(Optional.of(profile));
    }
}
