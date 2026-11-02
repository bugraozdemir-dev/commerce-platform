package com.commerce.platform;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Gerçek SMTP yerine e-postaları yakalayan (ve istenirse hata veren) test posta göndericisi. */
@TestConfiguration
public class CapturingMailConfig {

    @Bean
    @Primary
    CapturingMailSender capturingMailSender() {
        return new CapturingMailSender();
    }

    public static class CapturingMailSender extends JavaMailSenderImpl {
        public final List<SimpleMailMessage> sent = new CopyOnWriteArrayList<>();
        public volatile boolean fail = false;

        @Override
        public void send(SimpleMailMessage... simpleMessages) {
            if (fail) {
                throw new MailSendException("simulated SMTP failure");
            }
            sent.addAll(List.of(simpleMessages));
        }
    }
}
