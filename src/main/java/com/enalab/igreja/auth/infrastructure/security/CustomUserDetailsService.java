package com.enalab.igreja.auth.infrastructure.security;

import com.enalab.igreja.auth.domain.UserId;
import com.enalab.igreja.auth.domain.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
class CustomUserDetailsService implements UserDetailsService {
    private final UserRepository users;

    @Override
    public CustomUserDetails loadUserByUsername(String username) {
        return users.findByUsername(username.trim().toLowerCase(Locale.ROOT))
                .map(CustomUserDetails::new)
                .orElseThrow(() -> new UsernameNotFoundException("Usuário não encontrado"));
    }

    Optional<CustomUserDetails> findById(UUID id) {
        return users.findById(UserId.generate(id)).map(CustomUserDetails::new);
    }
}
