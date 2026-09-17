package com.shortlink.linkapi.link;

import com.shortlink.linkapi.config.AppProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.stereotype.Component;

/**
 * Turns a client IP into the ip_hash column value - NFR-7 and IRD-001 section 3.
 *
 * <p>An IP address is personal data, so it is never stored and never logged. A salted hash
 * still supports distinct-visitor counting, because the same visitor produces the same hash,
 * while the value on its own identifies nobody.
 *
 * <p>The salt is what makes that true. Unsalted SHA-256 of an IPv4 address is reversible by
 * brute force in seconds - there are only about four billion of them. Rotating
 * APP_IP_HASH_SALT makes every previously stored hash uncorrelatable with new ones, which
 * IRD-001 section 2 records as the intended property rather than a side effect.
 */
@Component
public class IpHasher {

    private final String salt;

    public IpHasher(AppProperties properties) {
        this.salt = properties.ipHashSalt();
    }

    public String hash(String ip) {
        if (ip == null || ip.isBlank()) {
            return null;
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(salt.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest.digest(ip.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }
}
