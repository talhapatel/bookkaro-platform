package com.hungrycoders.bookkaro.payment.gateway;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * HMAC-SHA256 helpers. Payment providers PROVE a message came from them by signing it with a secret only
 * they and we know. We recompute the signature and compare.
 *
 * <p>Always compare with {@link MessageDigest#isEqual} (constant time): a normal {@code equals} stops at the
 * first different character, and attackers can measure that timing to guess a valid signature byte by byte.
 */
public final class Signatures {

    private Signatures() {
    }

    public static String hmacSha256Hex(String secret, String message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static boolean matches(String expectedHex, String receivedHex) {
        if (expectedHex == null || receivedHex == null) return false;
        return MessageDigest.isEqual(expectedHex.getBytes(StandardCharsets.UTF_8),
                receivedHex.trim().toLowerCase().getBytes(StandardCharsets.UTF_8));
    }
}
