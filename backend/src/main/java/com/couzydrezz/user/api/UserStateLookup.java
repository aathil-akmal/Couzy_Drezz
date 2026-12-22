package com.couzydrezz.user.api;

import java.util.Optional;

/** Cached user-state lookup used by the JWT authentication filter. */
public interface UserStateLookup {

    Optional<UserStateView> findState(long userId);
}
