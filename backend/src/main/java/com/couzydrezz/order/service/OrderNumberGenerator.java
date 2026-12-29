package com.couzydrezz.order.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import org.springframework.stereotype.Component;

/** Readable, non-sequential order numbers: CD-YYYYMMDD-XXXXXXXX (Sections 6.5 and 7.1). */
@Component
public class OrderNumberGenerator {

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int RANDOM_LENGTH = 8;
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.BASIC_ISO_DATE;

    private final SecureRandom random = new SecureRandom();
    private final Clock clock;

    public OrderNumberGenerator(Clock clock) {
        this.clock = clock;
    }

    public String next() {
        String date = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC).format(DATE_FORMAT);
        StringBuilder suffix = new StringBuilder(RANDOM_LENGTH);
        for (int index = 0; index < RANDOM_LENGTH; index++) {
            suffix.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return "CD-" + date + "-" + suffix;
    }
}
