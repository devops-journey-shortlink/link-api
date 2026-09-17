package com.shortlink.linkapi.link;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;
import org.springframework.stereotype.Component;

/**
 * Issues and verifies the per-link manage token that replaces user accounts in v1
 * (DOP-001 Non-Goals, IRD-001 decision 9).
 *
 * <p>The token is 32 random bytes rendered as 64 hex characters, returned once at creation and
 * never again. Only its SHA-256 is stored, which is also 64 hex characters and therefore fits
 * the CHAR(64) column exactly.
 *
 * <p>A plain SHA-256 is the right choice here and a bcrypt or Argon2 hash would not be. Those
 * exist to survive an offline attack on a low-entropy secret that a human chose; this secret
 * has 256 bits of entropy from SecureRandom, so there is nothing to brute-force. Their
 * deliberate slowness would instead be paid on every management request.
 */
@Component
public class ManageTokens {

    private static final int TOKEN_BYTES = 32;

    private final SecureRandom random = new SecureRandom();

    public String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    public String hash(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is mandated by the JDK. If it is missing the JVM is broken, not the input.
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    /**
     * Constant-time comparison (IRD-001 section 3). String.equals returns as soon as two bytes
     * differ, and that timing difference is measurable across many requests, which would let an
     * attacker recover a valid token one character at a time. MessageDigest.isEqual does not
     * short-circuit.
     *
     * <p>A null or blank presented token is a miss, not an error: IRD-001 section 4 requires a
     * missing token and a wrong token to be indistinguishable from a link that never existed.
     */
    public boolean matches(String presentedToken, String storedHash) {
        if (presentedToken == null || presentedToken.isBlank() || storedHash == null) {
            return false;
        }
        byte[] expected = storedHash.trim().getBytes(StandardCharsets.UTF_8);
        byte[] actual = hash(presentedToken).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, actual);
    }
}
