package com.couzydrezz.user.api;

/** Safe customer summary used by checkout and admin order detail. */
public record AccountSummary(long userId, String email, String firstName, String lastName, String phone) {}
