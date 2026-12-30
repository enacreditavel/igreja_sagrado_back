package com.enalab.igreja.auth.infrastructure.security;

import com.enalab.igreja.auth.application.AccessActor;
import com.enalab.igreja.auth.domain.ParishRole;
import com.enalab.igreja.auth.domain.Profile;
import com.enalab.igreja.auth.domain.User;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.CredentialsContainer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class CustomUserDetails implements UserDetails, CredentialsContainer {
    private final UUID id;
    private final String username;
    private final long passwordVersion;
    private final ParishRole parishRole;
    private final List<SimpleGrantedAuthority> authorities;
    private String password;

    CustomUserDetails(User user) {
        id = user.getUserId().id();
        username = user.getUsername();
        passwordVersion = user.getPasswordVersion();
        password = user.getPassword();
        parishRole = user.getParishRole();
        var effective = new ArrayList<SimpleGrantedAuthority>();
        effective.add(new SimpleGrantedAuthority("ROLE_PARISH_" + parishRole.name()));
        if (parishRole == ParishRole.SUPERUSER) {
            effective.add(new SimpleGrantedAuthority("ROLE_HOMELANDER"));
        }
        if (user.getProfiles().stream().map(Profile::getPermissions)
                .flatMap(permissions -> permissions.stream())
                .anyMatch(permission -> permission.name().equals("USER_READ"))) {
            effective.add(new SimpleGrantedAuthority("ROLE_USER_READ"));
        }
        authorities = List.copyOf(effective);
    }

    public UUID id() { return id; }

    public AccessActor accessActor() { return new AccessActor(id, parishRole); }

    public static CustomUserDetails from(User user) { return new CustomUserDetails(user); }

    public long passwordVersion() { return passwordVersion; }

    @Override
    public String getUsername() { return username; }

    @Override
    public String getPassword() { return password; }

    @Override
    public List<SimpleGrantedAuthority> getAuthorities() { return authorities; }

    @Override
    public void eraseCredentials() { password = null; }
}
