package com.shortlink.linkapi.link;

import com.shortlink.linkapi.config.AppProperties;
import java.security.SecureRandom;
import org.springframework.stereotype.Component;

/**
 * Base62 short-code generator - IRD-001 section 5.
 *
 * <p>SecureRandom, not Random. The product has no authentication, so the only thing stopping
 * someone from walking the whole set of live links is that a code cannot be guessed. A
 * predictable generator would make enumeration a matter of replaying the sequence, and every
 * seller redirect target would be readable by a stranger.
 *
 * <p>Uniqueness is deliberately NOT checked here. The database has the UNIQUE constraint and is
 * the only component that can decide uniqueness without a race; this class only produces
 * candidates, and {@link LinkService} handles the rejection.
 */
@Component
public class CodeGenerator {

    /** A-Z a-z 0-9, exactly as named in IRD-001 section 5. */
    private static final char[] ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789".toCharArray();

    private final SecureRandom random = new SecureRandom();
    private final int length;

    public CodeGenerator(AppProperties properties) {
        this.length = properties.codeLength();
    }

    public String generate() {
        char[] out = new char[length];
        for (int i = 0; i < length; i++) {
            // nextInt(bound) is uniform. Taking nextInt() % 62 instead would bias the first
            // few characters of the alphabet, shrinking the effective key space.
            out[i] = ALPHABET[random.nextInt(ALPHABET.length)];
        }
        return new String(out);
    }

    public int length() {
        return length;
    }
}
