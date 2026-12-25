package com.couzydrezz.auth.service;

import com.couzydrezz.auth.dto.AuthResponse;

/**
 * Internal result of issuing a session: the JSON body and the raw refresh
 * token that only the controller writes into the HttpOnly cookie.
 */
public record SessionResult(AuthResponse response, String rawRefreshToken) {}
