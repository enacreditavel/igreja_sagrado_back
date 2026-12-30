package com.enalab.igreja.auth.infrastructure.security;

import com.enalab.igreja.auth.domain.RegistrationChannel;
import com.enalab.igreja.auth.domain.RegistrationDelivery;
import com.enalab.igreja.auth.domain.RegistrationDeliveryUnavailableException;
import com.enalab.igreja.auth.domain.RegistrationDeliveryLimitException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.stream.Collectors;

@Component
class RegistrationProviders implements RegistrationDelivery {
    private final ObjectProvider<JavaMailSender> mail;
    private final String smtpHost;
    private final String sender;
    private final String serviceSid;
    private final String authorization;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private final JsonMapper json = JsonMapper.builder().build();

    RegistrationProviders(ObjectProvider<JavaMailSender> mail, @Value("${spring.mail.host:}") String smtpHost,
            @Value("${igreja.registration.mail-from:}") String sender,
            @Value("${igreja.registration.twilio.account-sid:}") String accountSid,
            @Value("${igreja.registration.twilio.auth-token:}") String token,
            @Value("${igreja.registration.twilio.service-sid:}") String serviceSid) {
        this.mail = mail;
        this.smtpHost = smtpHost;
        this.sender = sender;
        this.serviceSid = serviceSid;
        authorization = accountSid.matches("AC[0-9a-fA-F]{32}") && !token.isBlank()
                ? "Basic " + Base64.getEncoder().encodeToString((accountSid + ":" + token)
                    .getBytes(StandardCharsets.UTF_8))
                : "";
    }

    @Override
    public boolean isAvailable(RegistrationChannel channel) {
        return switch (channel) {
            case EMAIL -> !smtpHost.isBlank() && !sender.isBlank() && mail.getIfAvailable() != null;
            case SMS -> serviceSid.matches("VA[0-9a-fA-F]{32}") && !authorization.isEmpty();
        };
    }

    @Override
    public void sendEmail(String email, String code) {
        var message = new SimpleMailMessage();
        message.setFrom(sender);
        message.setTo(email);
        message.setSubject("Confirme seu cadastro na Área Pastoral");
        message.setText("Seu código de verificação é " + code
                + ". Ele expira em até 10 minutos. Se você não solicitou o cadastro, ignore esta mensagem.");
        try {
            var mailSender = mail.getIfAvailable();
            if (mailSender == null) {
                throw new RegistrationDeliveryUnavailableException();
            }
            mailSender.send(message);
        } catch (MailException | IllegalArgumentException ex) {
            throw new RegistrationDeliveryUnavailableException();
        }
    }

    @Override
    public String sendSms(String phone) {
        var response = post("Verifications", Map.of("To", phone, "Channel", "sms"));
        if (response.statusCode() == 429) {
            throw new RegistrationDeliveryLimitException();
        }
        var body = parse(response);
        String sid = body.path("sid").asText("");
        if (!sid.matches("VE[0-9a-fA-F]{32}") || !matchesChannel(body, phone)
                || !body.path("status").asText("").equals("pending")) {
            throw new RegistrationDeliveryUnavailableException();
        }
        return sid;
    }

    @Override
    public Verification verifySms(String verificationSid, String phone, String code) {
        if (verificationSid == null || !verificationSid.matches("VE[0-9a-fA-F]{32}")) {
            return Verification.EXPIRED;
        }
        var response = post("VerificationCheck", Map.of("VerificationSid", verificationSid, "Code", code));
        if (response.statusCode() == 404) {
            return Verification.EXPIRED;
        }
        if (response.statusCode() == 429) {
            return Verification.LIMITED;
        }
        var body = parse(response);
        if (!verificationSid.equals(body.path("sid").asText("")) || !matchesChannel(body, phone)) {
            throw new RegistrationDeliveryUnavailableException();
        }
        return switch (body.path("status").asText("")) {
            case "approved" -> Verification.APPROVED;
            case "pending" -> Verification.INVALID;
            case "expired", "canceled", "deleted" -> Verification.EXPIRED;
            case "max_attempts_reached" -> Verification.LIMITED;
            default -> throw new RegistrationDeliveryUnavailableException();
        };
    }

    private boolean matchesChannel(JsonNode node, String phone) {
        return serviceSid.equals(node.path("service_sid").asText(""))
                && "sms".equals(node.path("channel").asText(""))
                && phone.equals(node.path("to").asText(""));
    }

    private HttpResponse<String> post(String operation, Map<String, String> fields) {
        if (!isAvailable(RegistrationChannel.SMS)) {
            throw new RegistrationDeliveryUnavailableException();
        }
        String form = fields.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        var request = HttpRequest.newBuilder(URI.create("https://verify.twilio.com/v2/Services/" + serviceSid + "/" + operation))
                .timeout(Duration.ofSeconds(6))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Authorization", authorization)
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new RegistrationDeliveryUnavailableException();
        } catch (IOException ex) {
            throw new RegistrationDeliveryUnavailableException();
        }
    }

    private JsonNode parse(HttpResponse<String> response) {
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new RegistrationDeliveryUnavailableException();
        }
        try {
            return json.readTree(response.body());
        } catch (RuntimeException ex) {
            throw new RegistrationDeliveryUnavailableException();
        }
    }
}
