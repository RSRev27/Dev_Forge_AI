package com.devforge.ai.backend.service;

import com.devforge.ai.backend.exception.DuplicateUsernameException;
import com.devforge.ai.backend.exception.LastAdminException;
import com.devforge.ai.backend.exception.UserNotFoundException;
import com.devforge.ai.backend.model.AppUser;
import com.devforge.ai.backend.model.UserRole;
import com.devforge.ai.backend.repository.UserDatabaseRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class UserService {

    private final UserDatabaseRepository userDatabaseRepository;
    private final PasswordEncoder passwordEncoder;

    private final Map<String, AppUser> users = new ConcurrentHashMap<>();
    private final AtomicLong inMemoryIdSequence = new AtomicLong(1);

    public UserService(
            UserDatabaseRepository userDatabaseRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.userDatabaseRepository = userDatabaseRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public Optional<AppUser> findByUsername(String username) {
        String normalizedUsername = normalizeUsername(username);

        if (isDatabaseEnabled()) {
            return userDatabaseRepository.findByUsername(normalizedUsername);
        }

        return Optional.ofNullable(users.get(normalizedUsername));
    }

    public List<AppUser> listUsers() {
        if (isDatabaseEnabled()) {
            return userDatabaseRepository.findAll();
        }

        return users.values()
                .stream()
                .sorted(Comparator.comparing(AppUser::getUsername))
                .toList();
    }

    public AppUser createUser(String username, String rawPassword, UserRole role) {
        String normalizedUsername = normalizeUsername(username);

        if (findByUsername(normalizedUsername).isPresent()) {
            throw new DuplicateUsernameException(normalizedUsername);
        }

        AppUser user = new AppUser(
                normalizedUsername,
                passwordEncoder.encode(rawPassword),
                role
        );

        if (isDatabaseEnabled()) {
            return userDatabaseRepository.create(user);
        }

        user.setUserId(inMemoryIdSequence.getAndIncrement());
        users.put(normalizedUsername, user);

        return user;
    }

    public AppUser updateRole(String username, UserRole role) {
        String normalizedUsername = normalizeUsername(username);
        AppUser user = findByUsername(normalizedUsername)
                .orElseThrow(() -> new UserNotFoundException(normalizedUsername));

        if (wouldRemoveLastAdmin(user, role)) {
            throw new LastAdminException();
        }

        if (isDatabaseEnabled()) {
            userDatabaseRepository.updateRole(normalizedUsername, role);
        }

        user.setRole(role);

        return user;
    }

    public void deleteUser(String username) {
        String normalizedUsername = normalizeUsername(username);
        AppUser user = findByUsername(normalizedUsername)
                .orElseThrow(() -> new UserNotFoundException(normalizedUsername));

        if (wouldRemoveLastAdmin(user, null)) {
            throw new LastAdminException();
        }

        if (isDatabaseEnabled()) {
            userDatabaseRepository.deleteByUsername(normalizedUsername);
            return;
        }

        users.remove(normalizedUsername);
    }

    /**
     * Verifies a login attempt. Returns empty for both an unknown username and a wrong password so
     * that callers cannot distinguish the two and probe for valid usernames.
     */
    public Optional<AppUser> authenticate(String username, String rawPassword) {
        if (username == null || rawPassword == null) {
            return Optional.empty();
        }

        Optional<AppUser> user = findByUsername(username);

        if (user.isEmpty()) {
            return Optional.empty();
        }

        if (!passwordEncoder.matches(rawPassword, user.get().getPasswordHash())) {
            return Optional.empty();
        }

        return user;
    }

    /**
     * Demoting or deleting the only remaining administrator would leave nobody able to manage
     * users, so it is refused.
     */
    private boolean wouldRemoveLastAdmin(AppUser user, UserRole newRole) {
        if (user.getRole() != UserRole.ADMIN || newRole == UserRole.ADMIN) {
            return false;
        }

        long remainingAdmins = listUsers()
                .stream()
                .filter(candidate -> candidate.getRole() == UserRole.ADMIN)
                .filter(candidate -> !candidate.getUsername().equals(user.getUsername()))
                .count();

        return remainingAdmins == 0;
    }

    private String normalizeUsername(String username) {
        return username == null ? "" : username.trim();
    }

    private boolean isDatabaseEnabled() {
        return userDatabaseRepository.isEnabled();
    }
}
