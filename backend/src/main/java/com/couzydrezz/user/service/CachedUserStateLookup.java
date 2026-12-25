package com.couzydrezz.user.service;

import com.couzydrezz.config.AuthProperties;
import com.couzydrezz.user.api.UserStateLookup;
import com.couzydrezz.user.api.UserStateView;
import com.couzydrezz.user.entity.UserEntity;
import com.couzydrezz.user.repository.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.stereotype.Service;

/**
 * 60-second cached account-state lookup (Section 8.5). The JWT filter calls
 * this on every authenticated request so token-version bumps and account
 * disabling become effective within one minute; service mutations evict the
 * entry immediately so a fresh token never races the cache.
 */
@Service
public class CachedUserStateLookup implements UserStateLookup {

    private final UserRepository userRepository;
    private final Clock clock;
    private final Duration ttl;
    private final ConcurrentMap<Long, CacheEntry> cache = new ConcurrentHashMap<>();

    public CachedUserStateLookup(UserRepository userRepository, AuthProperties properties, Clock clock) {
        this.userRepository = userRepository;
        this.clock = clock;
        this.ttl = properties.userStateCacheTtl() == null
                ? Duration.ofSeconds(60)
                : properties.userStateCacheTtl();
    }

    @Override
    public Optional<UserStateView> findState(long userId) {
        Instant now = clock.instant();
        CacheEntry cached = cache.get(userId);
        if (cached != null && now.isBefore(cached.loadedAt().plus(ttl))) {
            return cached.state();
        }
        Optional<UserStateView> loaded = userRepository
                .findById(userId)
                .map(entity -> new UserStateView(
                        entity.getId(), entity.getStatus(), entity.getTokenVersion()));
        cache.put(userId, new CacheEntry(loaded, now));
        return loaded;
    }

    /** Evicts a user's cached state after a token-version, status or password change. */
    public void evict(long userId) {
        cache.remove(userId);
    }

    /** Visible for tests. */
    public void clear() {
        cache.clear();
    }

    private record CacheEntry(Optional<UserStateView> state, Instant loadedAt) {}
}
