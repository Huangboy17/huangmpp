package com.huangbuild.mpp.io;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.huangbuild.mpp.model.ParseResult;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Serializes ParseResult to UTF-8 JSON with ISO 8601 date/time strings
 * and writes safely to the target output directory without overwriting input files.
 */
public final class JsonOutputWriter {

    private final ObjectMapper objectMapper;

    public JsonOutputWriter() {
        this.objectMapper = new ObjectMapper();
        this.objectMapper.registerModule(new JavaTimeModule());
        this.objectMapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        this.objectMapper.enable(SerializationFeature.INDENT_OUTPUT);
    }

    public ObjectMapper getObjectMapper() {
        return objectMapper;
    }

    /**
     * Resolves the output JSON path inside {@code outputDir}, preserving the original base filename.
     * Guarantees the resolved output path will never overwrite {@code inputFile}.
     */
    public Path resolveOutputPath(Path inputFile, Path outputDir) throws IOException {
        Path normalizedInput = inputFile.toAbsolutePath().normalize();
        Path normalizedOutputDir = outputDir.toAbsolutePath().normalize();

        String originalFileName = normalizedInput.getFileName().toString();
        String baseName = stripExtension(originalFileName);
        if (baseName.isBlank()) {
            baseName = originalFileName;
        }

        Path candidate = normalizedOutputDir.resolve(baseName + ".json").normalize();
        if (candidate.equals(normalizedInput)) {
            candidate = normalizedOutputDir.resolve(baseName + ".parsed.json").normalize();
        }
        if (candidate.equals(normalizedInput)) {
            throw new IOException("Duong dan file dau ra trung voi file dau vao: " + candidate);
        }
        return candidate;
    }

    /**
     * Writes the ParseResult to the output directory, creating the directory if needed.
     */
    public Path writeToOutputDirectory(ParseResult result, Path inputFile, Path outputDir) throws IOException {
        Path normalizedOutputDir = outputDir.toAbsolutePath().normalize();
        Files.createDirectories(normalizedOutputDir);

        Path outputPath = resolveOutputPath(inputFile, normalizedOutputDir);
        String json = toJson(result);
        Files.writeString(outputPath, json, StandardCharsets.UTF_8);
        return outputPath;
    }

    public String toJson(ParseResult result) throws IOException {
        return objectMapper.writeValueAsString(result);
    }

    public String toCompactJson(ParseResult result) throws IOException {
        return objectMapper.writer().without(SerializationFeature.INDENT_OUTPUT).writeValueAsString(result);
    }

    private static String stripExtension(String fileName) {
        int lastDot = fileName.lastIndexOf('.');
        if (lastDot <= 0) {
            return fileName;
        }
        return fileName.substring(0, lastDot);
    }
}
