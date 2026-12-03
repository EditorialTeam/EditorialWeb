package com.editorial.mail.service;

import com.editorial.mail.dto.SendEmailVerificationRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class MailServiceTest {

    @Mock
    private JavaMailSender javaMailSender;

    private MailService mailService;

    @BeforeEach
    void setUp() {
        mailService = new MailService(javaMailSender);
        ReflectionTestUtils.setField(mailService, "senderMail", "editorial.site@yandex.ru");
    }

    @Test
    void shouldSendVerificationEmailWithExpectedFields() {
        SendEmailVerificationRequest request = new SendEmailVerificationRequest("user@example.com", "123456");

        mailService.sendSmtpMessage(request);

        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(javaMailSender).send(captor.capture());

        SimpleMailMessage message = captor.getValue();
        assertArrayEquals(new String[]{"user@example.com"}, message.getTo());
        assertEquals("editorial.site@yandex.ru", message.getFrom());
        assertEquals("Подтверждение регистрации - Editorial", message.getSubject());
        assertEquals("Ваш код - 123456", message.getText());
    }

    @Test
    void shouldPropagateMailExceptionWhenSendingFails() {
        doThrow(new MailSendException("SMTP error")).when(javaMailSender).send(any(SimpleMailMessage.class));

        SendEmailVerificationRequest request = new SendEmailVerificationRequest("user@example.com", "123456");

        assertThrows(MailSendException.class, () -> mailService.sendSmtpMessage(request));
    }
}
