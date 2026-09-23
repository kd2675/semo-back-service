package semo.back.service.feature.appearance.biz;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

/** Public, versioned theme identifiers; visual assets belong to the frontend catalogue. */
public final class ClubThemeCatalog {
    public static final String DEFAULT_THEME = "base-semo";
    public static final Set<String> KEYS = loadKeys();

    private static Set<String> loadKeys() {
        var resource = ClubThemeCatalog.class.getResourceAsStream("/club-theme-keys.txt");

        if (resource == null) {
            throw new IllegalStateException(
                    "Missing generated club-theme-keys.txt; run frontend themes:sync before release.");
        }

        try (var reader =
                new BufferedReader(new InputStreamReader(resource, StandardCharsets.UTF_8))) {
            List<String> keys =
                    reader.lines()
                            .map(String::strip)
                            .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                            .toList();
            Set<String> uniqueKeys = Set.copyOf(keys);

            if (uniqueKeys.size() != keys.size()
                    || !uniqueKeys.contains(DEFAULT_THEME)
                    || uniqueKeys.stream()
                            .anyMatch(
                                    key ->
                                            key.length() > 60
                                                    || !key.matches(
                                                            "[a-z][a-z0-9]*-[a-z][a-z0-9]*"))) {
                throw new IllegalStateException("Invalid generated club theme catalogue.");
            }

            return uniqueKeys;
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Failed to read generated club theme catalogue.", exception);
        }
    }

    private ClubThemeCatalog() {}
}
