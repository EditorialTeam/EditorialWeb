package com.editorial.mail.service;

import com.editorial.mail.dto.SendEmailVerificationRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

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

        mailSender.send(message);
    }
}
