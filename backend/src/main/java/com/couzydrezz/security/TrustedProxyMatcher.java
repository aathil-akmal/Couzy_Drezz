package com.couzydrezz.security;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;

/**
 * Matches literal IP addresses against configured trusted-proxy IPs and CIDR
 * blocks without performing DNS resolution. IPv4-mapped IPv6 addresses are
 * normalised to IPv4 so a dual-stack proxy configuration behaves predictably.
 */
final class TrustedProxyMatcher {

    private final List<Subnet> subnets;

    private TrustedProxyMatcher(List<Subnet> subnets) {
        this.subnets = List.copyOf(subnets);
    }

    static TrustedProxyMatcher from(List<String> entries) {
        if (entries == null || entries.isEmpty()) {
            return new TrustedProxyMatcher(List.of());
        }
        List<Subnet> parsed = new ArrayList<>();
        for (String entry : entries) {
            if (entry == null || entry.isBlank()) {
                continue;
            }
            parsed.add(Subnet.parse(entry.trim()));
        }
        return new TrustedProxyMatcher(parsed);
    }

    boolean isEmpty() {
        return subnets.isEmpty();
    }

    boolean matches(String address) {
        byte[] candidate = parseLiteral(address);
        if (candidate == null) {
            return false;
        }
        for (Subnet subnet : subnets) {
            if (subnet.matches(candidate)) {
                return true;
            }
        }
        return false;
    }

    static byte[] parseLiteral(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.isEmpty() || value.length() > 45 || value.indexOf('%') >= 0) {
            return null;
        }
        if (value.indexOf(':') < 0) {
            return parseIpv4(value);
        }
        if (!value.matches("[0-9a-fA-F:.]+")) {
            return null;
        }
        try {
            byte[] bytes = InetAddress.getByName(value).getAddress();
            if (bytes.length == 4) {
                return bytes;
            }
            if (bytes.length != 16) {
                return null;
            }
            boolean mapped = true;
            for (int index = 0; index < 10; index++) {
                if (bytes[index] != 0) {
                    mapped = false;
                    break;
                }
            }
            if (mapped
                    && bytes[10] == (byte) 0xff
                    && bytes[11] == (byte) 0xff) {
                return new byte[] {bytes[12], bytes[13], bytes[14], bytes[15]};
            }
            return bytes;
        } catch (UnknownHostException exception) {
            return null;
        }
    }

    private static byte[] parseIpv4(String value) {
        String[] parts = value.split("\\.", -1);
        if (parts.length != 4) {
            return null;
        }
        byte[] octets = new byte[4];
        for (int index = 0; index < parts.length; index++) {
            String part = parts[index];
            if (part.isEmpty() || part.length() > 3) {
                return null;
            }
            for (int character = 0; character < part.length(); character++) {
                if (!Character.isDigit(part.charAt(character))) {
                    return null;
                }
            }
            int octet = Integer.parseInt(part);
            if (octet > 255) {
                return null;
            }
            octets[index] = (byte) octet;
        }
        return octets;
    }

    private record Subnet(byte[] network, int prefixBits) {

        static Subnet parse(String value) {
            int slash = value.indexOf('/');
            if (slash >= 0 && value.indexOf('/', slash + 1) >= 0) {
                throw invalid(value);
            }
            String addressPart = slash >= 0 ? value.substring(0, slash) : value;
            byte[] network = parseLiteral(addressPart);
            if (network == null) {
                throw invalid(value);
            }
            int maximumBits = network.length * 8;
            int prefixBits = maximumBits;
            if (slash >= 0) {
                String prefixPart = value.substring(slash + 1);
                if (prefixPart.isEmpty() || !prefixPart.chars().allMatch(Character::isDigit)) {
                    throw invalid(value);
                }
                try {
                    prefixBits = Integer.parseInt(prefixPart);
                } catch (NumberFormatException exception) {
                    throw invalid(value);
                }
                if (prefixBits < 0 || prefixBits > maximumBits) {
                    throw invalid(value);
                }
            }
            return new Subnet(network, prefixBits);
        }

        boolean matches(byte[] candidate) {
            if (candidate.length != network.length) {
                return false;
            }
            int fullBytes = prefixBits / 8;
            for (int index = 0; index < fullBytes; index++) {
                if (candidate[index] != network[index]) {
                    return false;
                }
            }
            int remainingBits = prefixBits % 8;
            if (remainingBits == 0) {
                return true;
            }
            int mask = (0xff << (8 - remainingBits)) & 0xff;
            return (candidate[fullBytes] & mask) == (network[fullBytes] & mask);
        }

        private static IllegalStateException invalid(String value) {
            return new IllegalStateException(
                    "Invalid trusted proxy entry '" + value + "'; use a literal IP address or CIDR block.");
        }
    }
}
