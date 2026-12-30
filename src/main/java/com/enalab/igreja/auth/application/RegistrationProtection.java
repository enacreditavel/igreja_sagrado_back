package com.enalab.igreja.auth.application;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

@Component
class RegistrationProtection {
    private final SecureRandom random = new SecureRandom();
    private final SecretKeySpec key;
    private final SecretKeySpec rateKey;

    RegistrationProtection(@Value("${igreja.registration.secret:}") String secret,
            @Value("${igreja.auth.jwt.secret}") String jwtSecret) {
        SecretKeySpec configuredKey = null;
        if (!secret.isBlank()) {
            try {
                byte[] bytes = Base64.getDecoder().decode(secret);
                if (bytes.length >= 32) {
                    configuredKey = new SecretKeySpec(bytes, "HmacSHA256");
                }
            } catch (IllegalArgumentException ignored) {
                // Invalid configuration leaves the public flow unavailable.
            }
        }
        key = configuredKey;
        rateKey = new SecretKeySpec(Base64.getDecoder().decode(jwtSecret), "HmacSHA256");
    }

    boolean available() {
        return key != null;
    }

    String newCode() {
        return String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
    }

    String codeHash(UUID id, String code) {
        return digest("code:" + id + ":" + code);
    }

    boolean matches(UUID id, String code, String hash) {
        return hash != null && MessageDigest.isEqual(hash.getBytes(StandardCharsets.US_ASCII),
                codeHash(id, code).getBytes(StandardCharsets.US_ASCII));
    }

    String digest(String input) {
        return digest(input, key);
    }

    String rateDigest(String input) {
        return digest("parish-rate:" + input, rateKey);
    }

    private String digest(String input, SecretKeySpec secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(secret);
            return HexFormat.of().formatHex(mac.doFinal(input.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Não foi possível inicializar a proteção de cadastro.");
        }
    }

    String originKey(String remoteAddress) {
        if (remoteAddress.indexOf(':') >= 0) {
            try {
                byte[] bytes = InetAddress.getByName(remoteAddress).getAddress();
                if (bytes.length == 16) {
                    return HexFormat.of().formatHex(bytes, 0, 8);
                }
                return HexFormat.of().formatHex(bytes);
            } catch (UnknownHostException ignored) {
                return "unknown";
            }
        }
        return remoteAddress;
    }
}
