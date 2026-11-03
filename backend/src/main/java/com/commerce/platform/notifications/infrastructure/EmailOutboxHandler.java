package com.commerce.platform.notifications.infrastructure;

import com.commerce.platform.notifications.OutboxHandler;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
class EmailOutboxHandler implements OutboxHandler {

    private final JavaMailSender mailSender;
    private final ObjectMapper mapper;
    private final String from;

    EmailOutboxHandler(JavaMailSender mailSender, ObjectMapper mapper, @Value("${app.mail.from}") String from) {
        this.mailSender = mailSender;
        this.mapper = mapper;
        this.from = from;
    }

    @Override
    public String eventType() {
        return "EMAIL";
    }

    @Override
    public void handle(String payloadJson) throws Exception {
        JsonNode p = mapper.readTree(payloadJson);
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(p.get("to").asText());
        message.setSubject(p.get("subject").asText());
        message.setText(p.get("body").asText());
        mailSender.send(message);
    }
}
