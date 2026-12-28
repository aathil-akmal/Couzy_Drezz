package com.couzydrezz.payment.gateway;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

/**
 * PayHere-compatible md5sig and dedup-digest helpers (Sections 7.8 and 9.3),
 * shared by the fake adapter and its local notification simulator.
 */
public final class PayHereSignature {

    private PayHereSignature() {}

    /** UPPER(md5(merchant_id + order_id + payhere_amount + payhere_currency + status_code + UPPER(md5(secret)))). */
    public static String notifySignature(
            String merchantId,
            String merchantSecret,
            String orderId,
            String amount,
            String currency,
            String statusCode) {
        String secretHash = md5HexUpper(merchantSecret == null ? "" : merchantSecret);
        String material = nullToEmpty(merchantId)
                + nullToEmpty(orderId)
                + nullToEmpty(amount)
                + nullToEmpty(currency)
                + nullToEmpty(statusCode)
                + secretHash;
        return md5HexUpper(material);
    }

    /** SHA-256(merchant_id | order_id | payment_id | status_code | payhere_amount | payhere_currency). */
    public static String dedupDigest(
            String merchantId,
            String orderId,
            String paymentId,
            String statusCode,
            String amount,
            String currency) {
        String material = String.join(
                "|",
                nullToEmpty(merchantId),
                nullToEmpty(orderId),
                nullToEmpty(paymentId),
                nullToEmpty(statusCode),
                nullToEmpty(amount),
                nullToEmpty(currency));
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(material.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    public static String md5HexUpper(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] hash = digest.digest((value == null ? "" : value).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).toUpperCase(Locale.ROOT);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("MD5 is unavailable", exception);
        }
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
