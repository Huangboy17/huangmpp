package com.huangbuild.mpp.io;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Resolves CLI file paths cleanly on Windows, including recovery when the Windows
 * JVM launcher (CP1252) replaces non-Latin1 Unicode characters (e.g. Vietnamese)
 * in command-line arguments with '?'.
 */
public final class WindowsPathResolver {

    private WindowsPathResolver() {
    }

    /**
     * Resolves an input file path. If the argument contains '?' characters on Windows
     * (caused by ANSI argv conversion in java.exe), attempts deterministic segment-by-segment
     * resolution against existing filesystem entries via Java NIO Unicode APIs.
     *
     * @throws InvalidPathException if the path cannot be parsed or uniquely resolved
     */
    public static Path resolveExistingInputPath(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            throw new InvalidPathException(String.valueOf(rawPath), "Duong dan rong");
        }

        if (!isWindows() || !rawPath.contains("?")) {
            return Paths.get(rawPath);
        }

        Path recovered = tryRecoverWindowsUnicodePath(rawPath);
        if (recovered != null) {
            return recovered;
        }

        // Fall back to standard Paths.get so caller gets an informative InvalidPathException
        return Paths.get(rawPath);
    }

    /**
     * Resolves an output directory path, handling InvalidPathException cleanly.
     */
    public static Path resolveOutputDirectory(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            throw new InvalidPathException(String.valueOf(rawPath), "Thu muc dau ra rong");
        }
        if (isWindows() && rawPath.contains("?")) {
            Path recovered = tryRecoverWindowsUnicodePath(rawPath);
            if (recovered != null) {
                return recovered;
            }
        }
        return Paths.get(rawPath);
    }

    /**
     * Package-private for unit testing across platforms.
     */
    static Path tryRecoverWindowsUnicodePath(String rawPath) {
        String normalized = rawPath.replace('/', '\\');
        String rootStr;
        String remainder;

        if (normalized.length() >= 2 && normalized.charAt(1) == ':') {
            int startIdx = (normalized.length() >= 3 && normalized.charAt(2) == '\\') ? 3 : 2;
            rootStr = normalized.substring(0, startIdx);
            if (rootStr.length() == 2) {
                rootStr = rootStr + "\\";
            }
            remainder = normalized.substring(startIdx);
        } else if (normalized.startsWith("\\\\")) {
            // UNC path \\server\share\...
            int thirdSlash = normalized.indexOf('\\', 2);
            if (thirdSlash < 0) {
                return null;
            }
            int fourthSlash = normalized.indexOf('\\', thirdSlash + 1);
            if (fourthSlash < 0) {
                return null;
            }
            rootStr = normalized.substring(0, fourthSlash + 1);
            remainder = normalized.substring(fourthSlash + 1);
        } else {
            rootStr = Paths.get("").toAbsolutePath().toString();
            remainder = normalized;
        }

        Path current;
        try {
            current = Paths.get(rootStr);
        } catch (InvalidPathException ex) {
            return null;
        }

        if (!Files.exists(current)) {
            return null;
        }

        String[] segments = remainder.split("\\\\+");
        for (String segment : segments) {
            if (segment.isEmpty() || ".".equals(segment)) {
                continue;
            }
            if ("..".equals(segment)) {
                current = current.getParent();
                if (current == null) {
                    return null;
                }
                continue;
            }

            if (!segment.contains("?")) {
                Path direct = current.resolve(segment);
                if (Files.exists(direct)) {
                    current = direct;
                    continue;
                }
            }

            Path matched = findUniqueMatchingChild(current, segment);
            if (matched == null) {
                return null;
            }
            current = matched;
        }

        return current;
    }

    private static Path findUniqueMatchingChild(Path directory, String mangledSegment) {
        if (!Files.isDirectory(directory)) {
            return null;
        }
        Pattern pattern = buildSingleCharWildcardPattern(mangledSegment);
        List<Path> matches = new ArrayList<>();
        try (Stream<Path> children = Files.list(directory)) {
            children.forEach(child -> {
                Path fileName = child.getFileName();
                if (fileName != null && pattern.matcher(fileName.toString()).matches()) {
                    matches.add(child);
                }
            });
        } catch (IOException ex) {
            return null;
        }
        return matches.size() == 1 ? matches.get(0) : null;
    }

    /**
     * Converts a Windows-mangled filename where non-CP1252 characters became '?'
     * into a regex matching any single character at each '?' position.
     */
    static Pattern buildSingleCharWildcardPattern(String mangledSegment) {
        StringBuilder regex = new StringBuilder("^");
        for (int i = 0; i < mangledSegment.length(); i++) {
            char ch = mangledSegment.charAt(i);
            if (ch == '?') {
                regex.append(".");
            } else {
                regex.append(Pattern.quote(String.valueOf(ch)));
            }
        }
        regex.append("$");
        return Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    private static boolean isWindows() {
        String os = System.getProperty("os.name", "");
        return os.toLowerCase(Locale.ROOT).contains("win");
    }
}
