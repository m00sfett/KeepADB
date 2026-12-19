package de.hohnepeople.keepadb;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

/**
 * Static contract requiring a Fastlane "what's new" entry for the current versionCode in every
 * Fastlane locale (#1260: all locale directories, not only en-US).
 */
public class KeepADBFastlaneChangelogContractTest {
    @Test
    public void fastlaneChangelogExistsForCurrentVersionCodeInEveryLocale() throws IOException {
        String versionCode = currentVersionCode();
        List<Path> locales = fastlaneLocales();
        assertTrue("en-US must be among the Fastlane locales: " + locales,
                locales.contains(projectPath(FASTLANE_METADATA + "/en-US")));
        for (Path locale : locales) {
            Path changelog = locale.resolve("changelogs/" + versionCode + ".txt");
            assertTrue("Missing fastlane changelog for versionCode " + versionCode + ": "
                    + changelog, Files.isRegularFile(changelog));
            String text = new String(Files.readAllBytes(changelog), StandardCharsets.UTF_8);
            assertFalse("Fastlane changelog is empty: " + changelog, text.trim().isEmpty());
        }
    }

    @Test
    public void currentFastlaneChangelogStaysWithinFdroidLimitInEveryLocale() throws IOException {
        String versionCode = currentVersionCode();
        for (Path locale : fastlaneLocales()) {
            Path changelog = locale.resolve("changelogs/" + versionCode + ".txt");
            if (!Files.isRegularFile(changelog)) continue; // reported by the existence test
            String text = new String(Files.readAllBytes(changelog), StandardCharsets.UTF_8);
            assertTrue(changelog + " has " + characterCount(text) + " characters, limit is "
                    + MAX_CHANGELOG_CHARACTERS, isWithinLimit(text));
        }
    }

    private static final String FASTLANE_METADATA = "fastlane/metadata/android";

    private static List<Path> fastlaneLocales() throws IOException {
        List<Path> locales = new ArrayList<>();
        try (DirectoryStream<Path> dirs = Files.newDirectoryStream(projectPath(FASTLANE_METADATA),
                Files::isDirectory)) {
            for (Path dir : dirs) locales.add(dir);
        }
        Collections.sort(locales);
        return locales;
    }

    @Test
    public void limitBoundaryIsInclusive() {
        assertTrue(isWithinLimit(repeat("a", MAX_CHANGELOG_CHARACTERS)));
        assertFalse(isWithinLimit(repeat("a", MAX_CHANGELOG_CHARACTERS + 1)));
        // Supplementary code points count once, not as two UTF-16 units.
        assertTrue(isWithinLimit(repeat("\uD83D\uDE00", MAX_CHANGELOG_CHARACTERS)));
        assertFalse(isWithinLimit(repeat("\uD83D\uDE00", MAX_CHANGELOG_CHARACTERS + 1)));
    }

    private static final int MAX_CHANGELOG_CHARACTERS = 500;

    static int characterCount(String text) {
        return text.codePointCount(0, text.length());
    }

    static boolean isWithinLimit(String text) {
        return characterCount(text) <= MAX_CHANGELOG_CHARACTERS;
    }

    private static String repeat(String unit, int times) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < times; i++) {
            builder.append(unit);
        }
        return builder.toString();
    }

    private static String currentVersionCode() throws IOException {
        Matcher matcher = Pattern.compile("versionCode\\s+(\\d+)")
                .matcher(read("app/build.gradle"));
        assertTrue("Could not find versionCode in app/build.gradle", matcher.find());
        return matcher.group(1);
    }

    private static Path projectPath(String relativePath) {
        Path directory = Paths.get("").toAbsolutePath();
        while (directory != null && !Files.exists(directory.resolve("settings.gradle"))) {
            directory = directory.getParent();
        }
        if (directory == null) {
            throw new IllegalStateException("Could not locate project root");
        }
        return directory.resolve(relativePath);
    }

    private static String read(String relativePath) throws IOException {
        return new String(Files.readAllBytes(projectPath(relativePath)));
    }
}
