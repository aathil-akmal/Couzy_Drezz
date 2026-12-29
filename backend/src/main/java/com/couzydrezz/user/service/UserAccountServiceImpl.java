package com.couzydrezz.user.service;

import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.user.api.AccountSummary;
import com.couzydrezz.user.api.AdminBootstrapOutcome;
import com.couzydrezz.user.api.UserAccountService;
import com.couzydrezz.user.api.UserCredentials;
import com.couzydrezz.user.entity.RoleEntity;
import com.couzydrezz.user.entity.UserEntity;
import com.couzydrezz.user.entity.UserRoleEntity;
import com.couzydrezz.user.repository.RoleRepository;
import com.couzydrezz.user.repository.UserRepository;
import com.couzydrezz.user.repository.UserRoleRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Transactional account mutations and lookups behind the user module's published API. */
@Service
public class UserAccountServiceImpl implements UserAccountService {

    private static final String ROLES_TABLE_CUSTOMER = "CUSTOMER";
    private static final String ROLES_TABLE_ADMIN = "ADMIN";

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final UserRoleRepository userRoleRepository;
    private final CachedUserStateLookup userStateLookup;
    private final Clock clock;

    public UserAccountServiceImpl(
            UserRepository userRepository,
            RoleRepository roleRepository,
            UserRoleRepository userRoleRepository,
            CachedUserStateLookup userStateLookup,
            Clock clock) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.userRoleRepository = userRoleRepository;
        this.userStateLookup = userStateLookup;
        this.clock = clock;
    }

    @Override
    @Transactional
    public UserCredentials registerCustomer(
            String normalizedEmail,
            String passwordHash,
            String firstName,
            String lastName,
            String phone) {
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw registrationConflict();
        }
        Instant now = clock.instant();
        UserEntity user = new UserEntity(
                normalizedEmail, passwordHash, firstName.trim(), lastName.trim(), normalizePhone(phone), now);
        try {
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            throw registrationConflict();
        }
        assignRole(user.getId(), ROLES_TABLE_CUSTOMER, now);
        return toCredentials(user);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserCredentials> findByEmail(String normalizedEmail) {
        return userRepository.findByEmail(normalizedEmail).map(this::toCredentials);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserCredentials> findById(long userId) {
        return userRepository.findById(userId).map(this::toCredentials);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AccountSummary> findAccountSummary(long userId) {
        return userRepository.findById(userId).map(user -> new AccountSummary(
                user.getId(), user.getEmail(), user.getFirstName(), user.getLastName(), user.getPhone()));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, AccountSummary> findAccountSummaries(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, AccountSummary> result = new LinkedHashMap<>();
        for (UserEntity user : userRepository.findAllById(userIds)) {
            result.put(
                    user.getId(),
                    new AccountSummary(
                            user.getId(), user.getEmail(), user.getFirstName(), user.getLastName(), user.getPhone()));
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> findUserIdsByEmailContaining(String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        String escaped = query.trim()
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_");
        return userRepository.findIdsByEmailPattern("%" + escaped + "%");
    }

    @Override
    @Transactional
    public boolean lockActiveUser(long userId) {
        Optional<UserEntity> locked = userRepository.findByIdForUpdate(userId);
        return locked.isPresent() && locked.get().isActive();
    }

    @Override
    @Transactional
    public UserCredentials updateProfile(long userId, String firstName, String lastName, String phone) {
        UserEntity user = requireUser(userId);
        if (firstName != null) {
            user.setFirstName(firstName.trim());
        }
        if (lastName != null) {
            user.setLastName(lastName.trim());
        }
        if (phone != null) {
            user.setPhone(normalizePhone(phone));
        }
        user.touch(clock.instant());
        userRepository.save(user);
        return toCredentials(user);
    }

    @Override
    @Transactional
    public UserCredentials updatePasswordAndIncrementVersion(long userId, String newPasswordHash) {
        UserEntity user = requireUser(userId);
        user.setPasswordHash(newPasswordHash);
        user.incrementTokenVersion();
        user.touch(clock.instant());
        userRepository.save(user);
        userStateLookup.evict(userId);
        return toCredentials(user);
    }

    @Override
    @Transactional
    public int incrementTokenVersion(long userId) {
        UserEntity user = requireUser(userId);
        user.incrementTokenVersion();
        user.touch(clock.instant());
        userRepository.save(user);
        userStateLookup.evict(userId);
        return user.getTokenVersion();
    }

    @Override
    @Transactional
    public AdminBootstrapOutcome bootstrapAdmin(String normalizedEmail, String passwordHash) {
        Instant now = clock.instant();
        Optional<UserEntity> existing = userRepository.findByEmail(normalizedEmail);
        if (existing.isPresent()) {
            UserEntity user = existing.get();
            List<String> roles = userRoleRepository.findRoleNamesByUserId(user.getId());
            if (roles.contains(ROLES_TABLE_ADMIN)) {
                return AdminBootstrapOutcome.ALREADY_ADMIN;
            }
            assignRole(user.getId(), ROLES_TABLE_ADMIN, now);
            return AdminBootstrapOutcome.PROMOTED_EXISTING;
        }
        UserEntity user = new UserEntity(normalizedEmail, passwordHash, "Store", "Admin", null, now);
        userRepository.saveAndFlush(user);
        assignRole(user.getId(), ROLES_TABLE_ADMIN, now);
        return AdminBootstrapOutcome.CREATED;
    }

    private UserEntity requireUser(long userId) {
        return userRepository
                .findById(userId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Resource not found",
                        "The requested resource does not exist."));
    }

    private void assignRole(long userId, String roleName, Instant now) {
        RoleEntity role = roleRepository
                .findByName(roleName)
                .orElseThrow(() -> new IllegalStateException("Seed role is missing: " + roleName));
        if (userRoleRepository.existsByUserIdAndRoleId(userId, role.getId())) {
            return;
        }
        userRoleRepository.save(new UserRoleEntity(userId, role.getId(), now));
    }

    private UserCredentials toCredentials(UserEntity user) {
        List<String> roles = userRoleRepository.findRoleNamesByUserId(user.getId());
        return new UserCredentials(
                user.getId(),
                user.getEmail(),
                user.getPasswordHash(),
                user.getFirstName(),
                user.getLastName(),
                user.getPhone(),
                user.getStatus(),
                user.getTokenVersion(),
                roles,
                user.getCreatedAt());
    }

    private static String normalizePhone(String phone) {
        if (phone == null) {
            return null;
        }
        String trimmed = phone.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static ApiException registrationConflict() {
        return new ApiException(
                HttpStatus.CONFLICT,
                "REGISTRATION_CONFLICT",
                "Registration failed",
                "An account with this email cannot be registered.");
    }
}
