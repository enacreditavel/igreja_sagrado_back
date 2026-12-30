package com.enalab.igreja.auth.infrastructure.api;

import com.enalab.igreja.auth.infrastructure.security.CustomUserDetails;
import com.enalab.igreja.auth.infrastructure.security.JwtUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class VerificationResponses {
    private final JwtUtil jwt;

    ResponseEntity<Token> authenticated(CustomUserDetails user) {
        String token = jwt.generateToken(user);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token).body(new Token(token));
    }

    record Token(String token) {}
}
