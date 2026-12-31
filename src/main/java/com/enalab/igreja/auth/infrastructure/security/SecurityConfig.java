package com.enalab.igreja.auth.infrastructure.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.util.matcher.MediaTypeRequestMatcher;
import org.springframework.web.accept.HeaderContentNegotiationStrategy;

import java.net.URI;
import java.util.Set;

@Configuration
@EnableMethodSecurity
class SecurityConfig {
    @Bean
    @ConditionalOnWebApplication
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtUtil jwt, CustomUserDetailsService users,
            @Value("${igreja.frontend.session-url}") URI frontendSessionUrl) throws Exception {
        var html = new MediaTypeRequestMatcher(new HeaderContentNegotiationStrategy(), MediaType.TEXT_HTML);
        html.setIgnoredMediaTypes(Set.of(MediaType.ALL));

        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(errors -> errors.authenticationEntryPoint((request, response, exception) -> {
                    if (HttpMethod.GET.matches(request.getMethod())
                            && request.getRequestURI().equals(request.getContextPath() + "/api/auth/me")
                            && request.getHeader(HttpHeaders.AUTHORIZATION) == null
                            && html.matches(request)) {
                        response.setHeader(HttpHeaders.LOCATION, frontendSessionUrl.toASCIIString());
                        response.setHeader(HttpHeaders.VARY, HttpHeaders.ACCEPT);
                        response.setStatus(HttpStatus.FOUND.value());
                        return;
                    }
                    response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
                    response.setStatus(HttpStatus.UNAUTHORIZED.value());
                }))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/registration/organizations",
                                "/api/auth/registration/options", "/api/v1/calendar/public/events", "/api/liturgia-diaria").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/registration",
                                "/api/auth/login/verification/*/send", "/api/auth/login/verification/*/resend",
                                "/api/auth/login/verification/*/verify").permitAll()
                        .anyRequest().authenticated())
                .addFilterBefore(new JwtRequestFilter(jwt, users), UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    @Bean
    AuthenticationManager authenticationManager(CustomUserDetailsService users, PasswordEncoder passwords) {
        var provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(passwords);
        return new ProviderManager(provider);
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
