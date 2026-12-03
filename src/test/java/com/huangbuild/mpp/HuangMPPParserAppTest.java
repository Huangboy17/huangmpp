package com.huangbuild.mpp;

import com.fasterxml.jackson.databind.JsonNode;
import com.huangbuild.mpp.io.JsonOutputWriter;
import com.huangbuild.mpp.io.WindowsPathResolver;
import com.huangbuild.mpp.parser.MppParserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mpxj.Duration;
import org.mpxj.ProjectFile;
import org.mpxj.Task;
import org.mpxj.TimeUnit;
import org.mpxj.mspdi.MSPDIWriter;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class HuangMPPParserAppTest {

    @Test
    void shouldExportJsonPreservingOriginalFileNameAndNeverOverwriteInput(@TempDir Path tempDir) throws Exception {
        ProjectFile pf = new ProjectFile();
        pf.addDefaultBaseCalendar();
        pf.getProjectProperties().setProjectTitle("Tien Do Test CLI");
        Task task = pf.addTask();
        task.setName("Cong tac 1");
        task.setStart(LocalDateTime.of(2026, 8, 1, 8, 0));
        task.setFinish(LocalDateTime.of(2026, 8, 2, 17, 0));
        task.setDuration(Duration.getInstance(2, TimeUnit.DAYS));

        Path inputDir = tempDir.resolve("input");
        Path outputDir = tempDir.resolve("output");
        Files.createDirectories(inputDir);

        Path inputFile = inputDir.resolve("TienDo_DuAnA.xml");
        try (OutputStream os = Files.newOutputStream(inputFile)) {
            new MSPDIWriter().write(pf, os);
        }
        byte[] originalBytes = Files.readAllBytes(inputFile);

        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        HuangMPPParserApp app = new HuangMPPParserApp(
                new MppParserService(),
                new JsonOutputWriter(),
                new PrintStream(outBuf, true, StandardCharsets.UTF_8),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );

        int exitCode = app.run(new String[]{inputFile.toString(), "--output", outputDir.toString()});

        assertEquals(HuangMPPParserApp.EXIT_OK, exitCode, "stderr: " + errBuf.toString(StandardCharsets.UTF_8));
        Path expectedOutput = outputDir.resolve("TienDo_DuAnA.json");
        assertTrue(Files.exists(expectedOutput), "Output JSON should preserve original base filename");
        assertArrayEquals(originalBytes, Files.readAllBytes(inputFile), "Input file must remain untouched");

        JsonNode root = new JsonOutputWriter().getObjectMapper().readTree(Files.readString(expectedOutput, StandardCharsets.UTF_8));
        assertEquals("Tien Do Test CLI", root.get("project").get("name").asText());
        assertTrue(root.has("tasks"));
        assertTrue(root.has("relations"));
        assertTrue(root.has("resources"));
        assertTrue(root.has("assignments"));
        assertTrue(root.has("timephasedData"));
        assertTrue(root.has("warnings"));
        assertTrue(root.has("errors"));
        assertEquals(0, root.get("errors").size());
    }

    @Test
    void shouldReturnNonZeroExitCodeWhenNoArgumentsProvided() {
        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        HuangMPPParserApp app = new HuangMPPParserApp(
                new MppParserService(),
                new JsonOutputWriter(),
                new PrintStream(outBuf, true, StandardCharsets.UTF_8),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );

        int exitCode = app.run(new String[0]);
        assertEquals(HuangMPPParserApp.EXIT_INVALID_ARGS, exitCode);
        assertTrue(errBuf.toString(StandardCharsets.UTF_8).contains("HuangMPPParser.jar"));
    }

    @Test
    void shouldReturnParseErrorExitCodeForCorruptMppAndNotCreateJson(@TempDir Path tempDir) throws Exception {
        Path badMpp = tempDir.resolve("Broken.mpp");
        Files.writeString(badMpp, "corrupted binary data", StandardCharsets.UTF_8);
        Path outputDir = tempDir.resolve("output");

        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        HuangMPPParserApp app = new HuangMPPParserApp(
                new MppParserService(),
                new JsonOutputWriter(),
                new PrintStream(outBuf, true, StandardCharsets.UTF_8),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );

        int exitCode = app.run(new String[]{badMpp.toString(), "--output", outputDir.toString()});
        assertEquals(HuangMPPParserApp.EXIT_PARSE_ERROR, exitCode);
        assertTrue(errBuf.toString(StandardCharsets.UTF_8).contains("[LOI]"));
        assertFalse(Files.exists(outputDir.resolve("Broken.json")));
    }

    @Test
    void shouldNeverResolveOutputPathEqualToInputFile(@TempDir Path tempDir) throws Exception {
        Path sameDir = tempDir.resolve("output");
        Files.createDirectories(sameDir);
        Path jsonInput = sameDir.resolve("TienDo.json");
        Files.writeString(jsonInput, "{}", StandardCharsets.UTF_8);

        JsonOutputWriter writer = new JsonOutputWriter();
        Path resolved = writer.resolveOutputPath(jsonInput, sameDir);

        assertNotEquals(jsonInput.toAbsolutePath().normalize(), resolved);
        assertEquals("TienDo.parsed.json", resolved.getFileName().toString());
    }

    @Test
    void shouldRecoverWindowsMangledVietnameseUnicodePath(@TempDir Path tempDir) throws Exception {
        Path vnDir = tempDir.resolve("Thực hành Project");
        Files.createDirectories(vnDir);
        Path vnFile = vnDir.resolve("Dự án số 1.mpp");
        Files.writeString(vnFile, "dummy", StandardCharsets.UTF_8);

        String mangledPath = tempDir.toAbsolutePath() + "\\Th?c hành Project\\D? án s? 1.mpp";
        Path resolved = WindowsPathResolver.resolveExistingInputPath(mangledPath);

        assertEquals(vnFile.toAbsolutePath().normalize(), resolved.toAbsolutePath().normalize());
    }

    @Test
    void shouldReturnInvalidArgsInsteadOfCrashingOnUnresolvableIllegalPath() {
        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        HuangMPPParserApp app = new HuangMPPParserApp(
                new MppParserService(),
                new JsonOutputWriter(),
                new PrintStream(outBuf, true, StandardCharsets.UTF_8),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );

        int exitCode = app.run(new String[]{"Z:\\KhongTonTai\\file?.mpp"});
        assertEquals(HuangMPPParserApp.EXIT_INVALID_ARGS, exitCode);
        assertTrue(errBuf.toString(StandardCharsets.UTF_8).contains("[LOI]"));
    }

    @Test
    void shouldOutputCompactJsonToStdoutWithDisplayNameAndNoTimephased(@TempDir Path tempDir) throws Exception {
        ProjectFile pf = new ProjectFile();
        pf.addDefaultBaseCalendar();
        pf.getProjectProperties().setProjectTitle("Stdout Mode Project");
        Task task = pf.addTask();
        task.setName("Cong tac A");
        task.setStart(LocalDateTime.of(2026, 9, 1, 8, 0));
        task.setFinish(LocalDateTime.of(2026, 9, 2, 17, 0));
        task.setDuration(Duration.getInstance(2, TimeUnit.DAYS));

        Path inputFile = tempDir.resolve("random-uuid-1234.xml");
        try (OutputStream os = Files.newOutputStream(inputFile)) {
            new MSPDIWriter().write(pf, os);
        }

        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        HuangMPPParserApp app = new HuangMPPParserApp(
                new MppParserService(),
                new JsonOutputWriter(),
                new PrintStream(outBuf, true, StandardCharsets.UTF_8),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );

        int exitCode = app.run(new String[]{
                inputFile.toString(),
                "--stdout",
                "--no-timephased",
                "--display-name", "TienDo_KhachHang.mpp"
        });

        assertEquals(HuangMPPParserApp.EXIT_OK, exitCode);
        String stdoutJson = outBuf.toString(StandardCharsets.UTF_8).trim();
        JsonNode root = new JsonOutputWriter().getObjectMapper().readTree(stdoutJson);
        assertEquals("TienDo_KhachHang.mpp", root.get("metadata").get("sourceFile").asText());
        assertEquals("Stdout Mode Project", root.get("project").get("name").asText());
        assertEquals(0, root.get("timephasedData").size());
        assertEquals(0, root.get("errors").size());
    }

    @Test
    void shouldRejectNonOle2XmlRenamedToMppWhenStrictMppEnabled(@TempDir Path tempDir) throws Exception {
        Path fakeMpp = tempDir.resolve("FakeXml.mpp");
        Files.writeString(fakeMpp, "<?xml version=\"1.0\"?><Project></Project>", StandardCharsets.UTF_8);

        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        HuangMPPParserApp app = new HuangMPPParserApp(
                new MppParserService(),
                new JsonOutputWriter(),
                new PrintStream(outBuf, true, StandardCharsets.UTF_8),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );

        int exitCode = app.run(new String[]{fakeMpp.toString(), "--stdout", "--strict-mpp"});
        assertEquals(HuangMPPParserApp.EXIT_PARSE_ERROR, exitCode);
        JsonNode root = new JsonOutputWriter().getObjectMapper().readTree(outBuf.toString(StandardCharsets.UTF_8).trim());
        assertFalse(root.get("errors").isEmpty());
        assertTrue(root.get("errors").get(0).asText().contains("OLE2"));
    }
}
