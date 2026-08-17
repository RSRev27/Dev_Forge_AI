package com.devforge.ai.backend.service;

import com.devforge.ai.backend.exception.DuplicateUsernameException;
import com.devforge.ai.backend.exception.LastAdminException;
import com.devforge.ai.backend.exception.UserNotFoundException;
import com.devforge.ai.backend.model.AppUser;
import com.devforge.ai.backend.model.UserRole;
import com.devforge.ai.backend.repository.UserDatabaseRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class UserServiceTest {

    private PasswordEncoder passwordEncoder;
    private UserService userService;

    @BeforeEach
    void setUp() {
        UserDatabaseRepository userDatabaseRepository = mock(UserDatabaseRepository.class);
        when(userDatabaseRepository.isEnabled()).thenReturn(false);

        passwordEncoder = new BCryptPasswordEncoder();
        userService = new UserService(userDatabaseRepository, passwordEncoder);
    }

    @Test
    void createdUserStoresAHashRatherThanThePlaintextPassword() {
        AppUser user = userService.createUser("alice", "super-secret", UserRole.OPERATOR);

        assertNotEquals("super-secret", user.getPasswordHash());
        assertTrue(passwordEncoder.matches("super-secret", user.getPasswordHash()));
        assertNotNull(user.getUserId());
    }

    @Test
    void usernamesAreTrimmedAndDuplicatesRejected() {
        userService.createUser("  alice  ", "password123", UserRole.VIEWER);

        assertTrue(userService.findByUsername("alice").isPresent());
        assertThrows(DuplicateUsernameException.class,
                () -> userService.createUser("alice", "password123", UserRole.VIEWER));
    }

    @Test
    void authenticateAcceptsCorrectPasswordAndRejectsEverythingElse() {
        userService.createUser("alice", "password123", UserRole.VIEWER);

        assertTrue(userService.authenticate("alice", "password123").isPresent());
        assertTrue(userService.authenticate("alice", "wrong-password").isEmpty());
        assertTrue(userService.authenticate("nobody", "password123").isEmpty());
        assertTrue(userService.authenticate(null, "password123").isEmpty());
        assertTrue(userService.authenticate("alice", null).isEmpty());
    }

    @Test
    void aNullUsernameLookupIsEmptyRatherThanThrowing() {
        assertTrue(userService.findByUsername(null).isEmpty());
    }

    @Test
    void listUsersIsSortedByUsername() {
        userService.createUser("zoe", "password123", UserRole.VIEWER);
        userService.createUser("adam", "password123", UserRole.VIEWER);

        List<AppUser> users = userService.listUsers();

        assertEquals(List.of("adam", "zoe"), users.stream().map(AppUser::getUsername).toList());
    }

    @Test
    void updateRoleChangesRoleAndRejectsUnknownUser() {
        userService.createUser("admin", "password123", UserRole.ADMIN);
        userService.createUser("alice", "password123", UserRole.VIEWER);

        assertEquals(UserRole.OPERATOR, userService.updateRole("alice", UserRole.OPERATOR).getRole());
        assertThrows(UserNotFoundException.class, () -> userService.updateRole("nobody", UserRole.VIEWER));
    }

    @Test
    void deleteUserRemovesUserAndRejectsUnknownUser() {
        userService.createUser("admin", "password123", UserRole.ADMIN);
        userService.createUser("alice", "password123", UserRole.VIEWER);

        userService.deleteUser("alice");

        assertTrue(userService.findByUsername("alice").isEmpty());
        assertThrows(UserNotFoundException.class, () -> userService.deleteUser("nobody"));
    }

    @Test
    void theLastAdminCannotBeDeletedOrDemoted() {
        userService.createUser("admin", "password123", UserRole.ADMIN);
        userService.createUser("alice", "password123", UserRole.VIEWER);

        assertThrows(LastAdminException.class, () -> userService.deleteUser("admin"));
        assertThrows(LastAdminException.class, () -> userService.updateRole("admin", UserRole.VIEWER));
    }

    @Test
    void anAdminCanBeRemovedOnceAnotherAdminExists() {
        userService.createUser("admin", "password123", UserRole.ADMIN);
        userService.createUser("second-admin", "password123", UserRole.ADMIN);

        assertDoesNotThrow(() -> userService.deleteUser("second-admin"));

        // "admin" is now the only one left, so the guard engages again.
        assertThrows(LastAdminException.class, () -> userService.deleteUser("admin"));
    }

    @Test
    void anAdminCanBeDemotedOnceAnotherAdminExists() {
        userService.createUser("admin", "password123", UserRole.ADMIN);
        userService.createUser("second-admin", "password123", UserRole.ADMIN);

        assertDoesNotThrow(() -> userService.updateRole("admin", UserRole.VIEWER));

        assertThrows(LastAdminException.class, () -> userService.updateRole("second-admin", UserRole.VIEWER));
    }

    @Test
    void promotingAnAdminToAdminIsNotTreatedAsRemovingTheLastAdmin() {
        userService.createUser("admin", "password123", UserRole.ADMIN);

        assertEquals(UserRole.ADMIN, userService.updateRole("admin", UserRole.ADMIN).getRole());
    }

    @Test
    void databaseModeDelegatesEveryOperationToTheRepository() {
        UserDatabaseRepository repository = mock(UserDatabaseRepository.class);
        when(repository.isEnabled()).thenReturn(true);
        UserService databaseUserService = new UserService(repository, passwordEncoder);

        AppUser stored = new AppUser(1L, "alice", "hash", UserRole.VIEWER, null);
        AppUser otherAdmin = new AppUser(2L, "admin", "hash", UserRole.ADMIN, null);
        when(repository.findByUsername("alice")).thenReturn(Optional.of(stored));
        when(repository.findByUsername("admin")).thenReturn(Optional.of(otherAdmin));
        when(repository.findByUsername("newcomer")).thenReturn(Optional.empty());
        when(repository.findAll()).thenReturn(List.of(stored, otherAdmin));
        when(repository.create(any(AppUser.class))).thenAnswer(invocation -> invocation.getArgument(0));

        assertEquals(List.of(stored, otherAdmin), databaseUserService.listUsers());
        assertEquals("newcomer",
                databaseUserService.createUser("newcomer", "password123", UserRole.VIEWER).getUsername());
        verify(repository).create(any(AppUser.class));

        assertEquals(UserRole.OPERATOR, databaseUserService.updateRole("alice", UserRole.OPERATOR).getRole());
        verify(repository).updateRole("alice", UserRole.OPERATOR);

        databaseUserService.deleteUser("alice");
        verify(repository).deleteByUsername("alice");
    }

    @Test
    void databaseModeStillRefusesToRemoveTheLastAdmin() {
        UserDatabaseRepository repository = mock(UserDatabaseRepository.class);
        when(repository.isEnabled()).thenReturn(true);
        UserService databaseUserService = new UserService(repository, passwordEncoder);

        AppUser onlyAdmin = new AppUser(1L, "admin", "hash", UserRole.ADMIN, null);
        when(repository.findByUsername("admin")).thenReturn(Optional.of(onlyAdmin));
        when(repository.findAll()).thenReturn(List.of(onlyAdmin));

        assertThrows(LastAdminException.class, () -> databaseUserService.deleteUser("admin"));
        verify(repository, never()).deleteByUsername(anyString());
    }
}
