package com.editorial.mail;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.context.TestPropertySource;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

@SpringBootTest
@TestPropertySource(properties = {
        "SPRING_MAIL_HOST=smtp.yandex.ru",
        "SPRING_MAIL_PORT=465",
        "SPRING_MAIL_USERNAME=editorial.site@yandex.ru",
        "SPRING_MAIL_PASSWORD=app-password",
        "SPRING_MAIL_SMTP_AUTH=true",
        "SPRING_MAIL_SMTP_SSL_ENABLE=true",
        "SPRING_MAIL_SMTP_STARTTLS_ENABLE=false",
        "SPRING_MAIL_SMTP_STARTTLS_REQUIRED=false",
        "MAIL_SENDER=Editorial <editorial.site@yandex.ru>"
})
class MailConfigurationTest {

    @Autowired
    private JavaMailSender mailSender;

    @Test
    void shouldBindYandexSmtpPropertiesToJavaMailSender() {
        JavaMailSenderImpl impl = assertInstanceOf(JavaMailSenderImpl.class, mailSender);
        assertEquals("smtp.yandex.ru", impl.getHost());
        assertEquals(465, impl.getPort());
        assertEquals("editorial.site@yandex.ru", impl.getUsername());
        assertEquals("app-password", impl.getPassword());
        assertEquals("UTF-8", impl.getDefaultEncoding());

        Properties props = impl.getJavaMailProperties();
        assertEquals("true", props.getProperty("mail.smtp.auth"));
        assertEquals("true", props.getProperty("mail.smtp.ssl.enable"));
        assertEquals("true", props.getProperty("mail.smtp.ssl.checkserveridentity"));
        assertEquals("false", props.getProperty("mail.smtp.starttls.enable"));
        assertEquals("false", props.getProperty("mail.smtp.starttls.required"));
    }
}
