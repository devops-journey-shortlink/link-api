package com.shortlink.linkapi.link;

import static org.assertj.core.api.Assertions.assertThat;

import com.shortlink.linkapi.support.TestConfig;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** IRD-001 section 9, unit level: generated codes are the configured length and Base62 only. */
class CodeGeneratorTest {

    private static final Pattern BASE62_ONLY = Pattern.compile("[A-Za-z0-9]+");

    @Test
    @DisplayName("10 000 generated codes are all 7 characters, Base62, and distinct")
    void generatesDistinctBase62CodesOfConfiguredLength() {
        CodeGenerator generator = new CodeGenerator(TestConfig.properties());
        Set<String> seen = new HashSet<>();

        for (int i = 0; i < 10_000; i++) {
            String code = generator.generate();
            assertThat(code).hasSize(7);
            assertThat(BASE62_ONLY.matcher(code).matches())
                    .as("code %s contains a character outside Base62", code)
                    .isTrue();
            seen.add(code);
        }

        // Not a uniqueness guarantee - the database owns that. This asserts the generator is
        // actually drawing from the whole space: a broken or seeded generator repeats quickly,
        // while 10 000 draws from 62^7 collide with a probability of roughly one in 70 000.
        assertThat(seen).hasSize(10_000);
    }

    @Test
    @DisplayName("code length follows APP_CODE_LENGTH rather than a constant")
    void honoursConfiguredLength() {
        CodeGenerator generator = new CodeGenerator(TestConfig.properties("http://localhost:8080", 10));
        assertThat(generator.generate()).hasSize(10);
    }
}
