package com.editorial.mail.controller;

import com.editorial.mail.dto.SendEmailVerificationRequest;
import com.editorial.mail.service.MailService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/internal/mail")
public class InternalMailController {
    private final MailService service;

    public InternalMailController(MailService service) {
        this.service = service;
    }


    @PostMapping("/verification")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void sendMail(@Valid @RequestBody SendEmailVerificationRequest request) {
        service.sendSmtpMessage(request);
    }
}
