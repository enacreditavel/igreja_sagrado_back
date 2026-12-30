package com.enalab.igreja.auth.infrastructure.security;

import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Component
public class JwtUtil {
    private static final String ISSUER = "igreja-back";
    private final SecretKey key;
    private final Duration duration;
    private final JwtParser parser;

    JwtUtil(@Value("${igreja.auth.jwt.secret}") String secret,
            @Value("${igreja.auth.jwt.duration}") Duration duration) {
        if (duration.isZero() || duration.isNegative()) {
            throw new IllegalArgumentException("A duração do token deve ser positiva.");
        }
        this.duration = duration;
        key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
        parser = Jwts.parser().verifyWith(key).requireIssuer(ISSUER).build();
    }

    public String generateToken(CustomUserDetails user) {
        Instant now = Instant.now();
        return Jwts.builder()
                .issuer(ISSUER)
                .subject(user.id().toString())
                .claim("pv", user.passwordVersion())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(duration)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    UserSession readSession(String token) {
        var claims = parser.parseSignedClaims(token).getPayload();
        UUID userId = UUID.fromString(claims.getSubject());
        Long passwordVersion = claims.get("pv", Long.class);
        return new UserSession(userId, passwordVersion == null ? 0 : passwordVersion);
    }

    record UserSession(UUID userId, long passwordVersion) {}
}
