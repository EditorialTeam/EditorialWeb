package com.editorial.mail.service;

import com.editorial.mail.dto.SendEmailVerificationRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class MailService {
    private final JavaMailSender mailSender;
    @Value("${mail.sender}")
    private String senderMail;

    public MailService(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    public void sendSmtpMessage(SendEmailVerificationRequest request) {
        SimpleMailMessage message = new SimpleMailMessage();

        message.setTo(request.email());
        message.setFrom(senderMail);
        message.setSubject("Подтверждение регистрации - Editorial");
        message.setText("Ваш код - " + request.emailCode());

        try {
            mailSender.send(message);
            log.info("Verification email sent to {}", request.email());
        } catch (MailException e) {
            log.error("Failed to send verification email to {}: {}", request.email(), e.getMessage(), e);
            throw e;
        }
    }
}
