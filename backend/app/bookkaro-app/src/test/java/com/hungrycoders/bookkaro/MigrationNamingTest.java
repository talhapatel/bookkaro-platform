package com.hungrycoders.bookkaro;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every module ships its own Flyway scripts in db/migration/&lt;module&gt;/. Versions must be unique
 * across ALL modules and stay inside the module's number range, otherwise Flyway fails at startup.
 */
class MigrationNamingTest {

    private static final Map<String, int[]> RANGES = Map.of(
            "platform", new int[]{1, 9}, "identity", new int[]{10, 19}, "catalog", new int[]{20, 29},
            "booking", new int[]{30, 39}, "payment", new int[]{40, 49}, "notification", new int[]{50, 59},
            "assistant", new int[]{60, 69});

    @Test
    void versionsAreUniqueAndInsideTheModuleRange() throws Exception {
        Resource[] scripts = new PathMatchingResourcePatternResolver().getResources("classpath*:db/migration/*/V*.sql");
        assertThat(scripts).isNotEmpty();
        Set<String> versions = new HashSet<>();
        for (Resource script : scripts) {
            String path = script.getURL().toString();
            String module = path.replaceAll(".*/db/migration/([^/]+)/.*", "$1");
            String version = script.getFilename().replaceAll("^V([0-9_]+)__.*", "$1");
            int major = Integer.parseInt(version.split("_")[0]);

            assertThat(versions.add(version)).as("duplicate Flyway version V%s", version).isTrue();
            assertThat(RANGES).as("unknown migration folder %s", module).containsKey(module);
            assertThat(major).as("%s uses V%s outside its range", module, version)
                    .isBetween(RANGES.get(module)[0], RANGES.get(module)[1]);
        }
    }
}
