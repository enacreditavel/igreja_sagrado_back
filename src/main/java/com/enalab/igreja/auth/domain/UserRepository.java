package com.enalab.igreja.auth.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface UserRepository {
    Optional<User> findByUsername(String username);
    Optional<User> findById(UserId id);
    Optional<User> findForProfileUpdate(UserId id);
    Optional<User> updateName(UserId id, String name);
    void updateAddress(UserId id, String address);
    void updateContact(UserId id, RegistrationChannel channel, String destination);
    void replaceProfiles(User user);
    void anonymize(UserId id, Instant now);
    User changeParishRole(UserId id, ParishRole parishRole);
    List<User> findAll();
    void create(User user);
    boolean replacePassword(UserId id, String passwordHash);
    boolean hasUsers();
    void saveFirstAdministrator(User user);
}
