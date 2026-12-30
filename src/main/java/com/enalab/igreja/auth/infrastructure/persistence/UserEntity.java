package com.enalab.igreja.auth.infrastructure.persistence;

import com.enalab.igreja.auth.domain.ParishRole;
import com.enalab.igreja.auth.domain.User;
import com.enalab.igreja.auth.domain.UserId;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Entity
@Table(name = "users")
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserEntity {
    @Id
    @EqualsAndHashCode.Include
    @Getter
    private UUID id;

    @Column(unique = true, nullable = false)
    @Getter
    private String username;

    @Column(nullable = false)
    private String password;

    @Column(nullable = false)
    private String email;

    @Column(length = 32)
    private String phone;

    @Column(length = 500)
    private String address;

    @Column(nullable = false)
    private long passwordVersion;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 16)
    private ParishRole parishRole;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private Instant createdAt;

    @Getter
    private Instant deletedAt;

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
            name = "user_profiles",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "profile_id")
    )
    @Builder.Default
    private Set<ProfileEntity> profiles = new HashSet<>();



    public static UserEntity from(User user){
        return UserEntity.builder()
                .id(user.getUserId().id())
                .username(user.getUsername())
                .password(user.getPassword())
                .email(user.getEmail())
                .phone(user.getPhone())
                .address(user.getAddress())
                .passwordVersion(user.getPasswordVersion())
                .parishRole(user.getParishRole())
                .name(user.getName())
                .createdAt(user.getCreatedAt())
                .profiles(user.getProfiles().stream().map(ProfileEntity::from).collect(Collectors.toSet()))
                .build();
    }

    public void replaceProfiles(Collection<ProfileEntity> selected) {
        profiles.retainAll(selected);
        profiles.addAll(selected);
    }

    public void anonymize(Instant now) {
        deletedAt = now;
        username = "~deleted~" + UUID.randomUUID();
        name = "Conta excluída";
        password = "";
        email = "";
        phone = null;
        address = null;
        parishRole = ParishRole.USER;
        passwordVersion++;
        profiles.clear();
    }

    public void changeParishRole(ParishRole role) {
        parishRole = role;
    }

    public void rename(String name) {
        this.name = name;
    }

    public void changeAddress(String address) {
        this.address = address;
    }

    public void changeContact(com.enalab.igreja.auth.domain.RegistrationChannel channel, String destination) {
        switch (channel) {
            case EMAIL -> email = destination;
            case SMS -> phone = destination;
        }
    }

    public User toDomain(){
        return User.builder()
                .userId(UserId.generate(this.id))
                .username(this.username)
                .password(this.password)
                .email(this.email)
                .phone(this.phone)
                .address(this.address)
                .passwordVersion(this.passwordVersion)
                .parishRole(this.parishRole)
                .name(this.name)
                .createdAt(this.createdAt)
                .profiles(this.profiles.stream().map(ProfileEntity::toDomain).collect(Collectors.toSet()))
                .build();
    }
}
