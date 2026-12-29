package com.couzydrezz.user.api;

import java.util.Optional;

/** Read-only address lookup used by the order module during checkout. */
public interface UserAddressLookup {

    Optional<AddressSnapshot> findAddressForUser(long userId, long addressId);
}
