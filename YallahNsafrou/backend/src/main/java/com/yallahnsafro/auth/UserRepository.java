package com.yallahnsafro.auth;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository {
    /** @throws DuplicateEmailException if the e-mail is already registered */
    void insert(User user);
    Optional<User> findById(UUID id);
    Optional<User> findByEmail(String normalizedEmail);
    /** Newest first. */
    List<User> findAll(int limit);
    /** Writes role, enabled, password hash and login state (everything mutable). */
    void update(User user);
    int count();

    class DuplicateEmailException extends RuntimeException {
        public DuplicateEmailException() { super("duplicate email"); }
    }
}
