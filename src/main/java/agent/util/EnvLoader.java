package agent.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lightweight loader for configuration values stored in a local {@code .env} file,
 * with fallback to operating-system environment variables.
 */
public final class EnvLoader {

    private final Map<String, String> values;

    private EnvLoader(Map<String, String> values) {
        this.values = Collections.unmodifiableMap(values);
    }

    /**
     * Loads key-value pairs from the given {@code .env} path if it exists.
     * Malformed lines and comments starting with {@code #} are ignored.
     *
     * @param envPath Path to the {@code .env} file.
     * @return An {@link EnvLoader} instance ready for lookups.
     */
    public static EnvLoader load(Path envPath) {
        Map<String, String> parsed = new HashMap<>();
        if (envPath != null && Files.isRegularFile(envPath)) {
            try {
                List<String> lines = Files.readAllLines(envPath, StandardCharsets.UTF_8);
                for (String rawLine : lines) {
                    String line = rawLine.trim();
                    if (line.isEmpty() || line.startsWith("#")) {
                        continue;
                    }
                    int eqIndex = line.indexOf('=');
                    if (eqIndex <= 0) {
                        continue;
                    }
                    String key = line.substring(0, eqIndex).trim();
                    String val = stripOptionalQuotes(line.substring(eqIndex + 1).trim());
                    if (!key.isEmpty()) {
                        parsed.put(key, val);
                    }
                }
            } catch (IOException ignored) {
                // Fall back gracefully to system environment variables if .env cannot be read.
            }
        }
        return new EnvLoader(parsed);
    }

    /**
     * Resolves a setting by checking OS environment variables first, then {@code .env}.
     *
     * @param key          Environment variable name.
     * @param defaultValue Fallback value if neither source defines a non-blank value.
     * @return Resolved value or {@code defaultValue}.
     */
    public String get(String key, String defaultValue) {
        String sysVal = System.getenv(key);
        if (sysVal != null && !sysVal.isBlank()) {
            return sysVal.trim();
        }
        String fileVal = values.get(key);
        if (fileVal != null && !fileVal.isBlank()) {
            return fileVal.trim();
        }
        return defaultValue;
    }

    private static String stripOptionalQuotes(String val) {
        if (val.length() >= 2) {
            boolean doubleQuoted = val.startsWith("\"") && val.endsWith("\"");
            boolean singleQuoted = val.startsWith("'") && val.endsWith("'");
            if (doubleQuoted || singleQuoted) {
                return val.substring(1, val.length() - 1);
            }
        }
        return val;
    }
}
