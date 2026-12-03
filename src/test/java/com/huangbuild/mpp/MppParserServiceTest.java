package com.huangbuild.mpp;

import com.huangbuild.mpp.model.ParseResult;
import com.huangbuild.mpp.parser.MppParserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mpxj.AssignmentField;
import org.mpxj.Duration;
import org.mpxj.ProjectCalendar;
import org.mpxj.ProjectFile;
import org.mpxj.Relation;
import org.mpxj.RelationType;
import org.mpxj.Resource;
import org.mpxj.ResourceAssignment;
import org.mpxj.ResourceType;
import org.mpxj.Task;
import org.mpxj.TimeUnit;
import org.mpxj.TimephasedWork;
import org.mpxj.mspdi.MSPDIWriter;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MppParserServiceTest {

    private final MppParserService parserService = new MppParserService();

    @Test
    void shouldReturnClearErrorWhenFileDoesNotExist(@TempDir Path tempDir) {
        Path missing = tempDir.resolve("KhongTonTai.mpp");
        ParseResult result = parserService.parseFile(missing);

        assertNull(result.project());
        assertFalse(result.errors().isEmpty());
        assertTrue(result.errors().get(0).contains("Khong tim thay file"));
    }

    @Test
    void shouldReturnClearErrorWhenPathIsDirectory(@TempDir Path tempDir) {
        ParseResult result = parserService.parseFile(tempDir);

        assertNull(result.project());
        assertFalse(result.errors().isEmpty());
        assertTrue(result.errors().get(0).contains("thu muc"));
    }

    @Test
    void shouldReturnClearErrorWhenFileIsEmpty(@TempDir Path tempDir) throws Exception {
        Path emptyMpp = tempDir.resolve("Empty.mpp");
        Files.write(emptyMpp, new byte[0]);

        ParseResult result = parserService.parseFile(emptyMpp);

        assertNull(result.project());
        assertFalse(result.errors().isEmpty());
        assertTrue(result.errors().get(0).contains("0 byte"));
    }

    @Test
    void shouldReturnClearErrorWhenMppFileIsCorrupted(@TempDir Path tempDir) throws Exception {
        Path corruptMpp = tempDir.resolve("Corrupt.mpp");
        Files.writeString(corruptMpp, "NOT A VALID OLE2 MPP BINARY FILE", StandardCharsets.UTF_8);

        ParseResult result = parserService.parseFile(corruptMpp);

        assertNull(result.project());
        assertFalse(result.errors().isEmpty());
        assertTrue(result.tasks().isEmpty());
    }

    @Test
    void shouldReturnClearErrorWhenFileFormatIsUnsupported(@TempDir Path tempDir) throws Exception {
        Path textFile = tempDir.resolve("notes.txt");
        Files.writeString(textFile, "Day la file van ban binh thuong khong phai MS Project.", StandardCharsets.UTF_8);

        ParseResult result = parserService.parseFile(textFile);

        assertNull(result.project());
        assertFalse(result.errors().isEmpty());
    }

    @Test
    void shouldReadRealMsProjectXmlFileEndToEndWithTimephasedData(@TempDir Path tempDir) throws Exception {
        ProjectFile source = new ProjectFile();
        ProjectCalendar cal = source.addDefaultBaseCalendar();
        source.setDefaultCalendar(cal);
        source.getProjectProperties().setProjectTitle("Tien Do Thi Cong Phan Than");
        source.getProjectProperties().setStartDate(LocalDateTime.of(2026, 7, 1, 8, 0));

        Task t1 = source.addTask();
        t1.setName("Lap dat van khuon san tang 1");
        t1.setStart(LocalDateTime.of(2026, 7, 1, 8, 0));
        t1.setFinish(LocalDateTime.of(2026, 7, 3, 17, 0));
        t1.setDuration(Duration.getInstance(3, TimeUnit.DAYS));

        Task t2 = source.addTask();
        t2.setName("Do be tong san tang 1");
        t2.setStart(LocalDateTime.of(2026, 7, 6, 8, 0));
        t2.setFinish(LocalDateTime.of(2026, 7, 6, 17, 0));
        t2.setDuration(Duration.getInstance(1, TimeUnit.DAYS));
        t2.addPredecessor(new Relation.Builder()
                .predecessorTask(t1)
                .type(RelationType.FINISH_START));

        Resource res = source.addResource();
        res.setName("Doi Be Tong 01");
        res.setType(ResourceType.WORK);

        ResourceAssignment assignment = t1.addResourceAssignment(res);
        assignment.setStart(LocalDateTime.of(2026, 7, 1, 8, 0));
        assignment.setFinish(LocalDateTime.of(2026, 7, 3, 17, 0));
        assignment.setUnits(100);
        assignment.setWork(Duration.getInstance(24, TimeUnit.HOURS));
        assignment.setActualWork(Duration.getInstance(8, TimeUnit.HOURS));
        assignment.setRemainingWork(Duration.getInstance(16, TimeUnit.HOURS));

        TimephasedWork actualDay1 = new TimephasedWork();
        actualDay1.setStart(LocalDateTime.of(2026, 7, 1, 8, 0));
        actualDay1.setFinish(LocalDateTime.of(2026, 7, 1, 17, 0));
        actualDay1.setAmountPerHour(Duration.getInstance(1, TimeUnit.HOURS));
        actualDay1.setTotalAmount(Duration.getInstance(8, TimeUnit.HOURS));

        TimephasedWork remainingDays = new TimephasedWork();
        remainingDays.setStart(LocalDateTime.of(2026, 7, 2, 8, 0));
        remainingDays.setFinish(LocalDateTime.of(2026, 7, 3, 17, 0));
        remainingDays.setAmountPerHour(Duration.getInstance(1, TimeUnit.HOURS));
        remainingDays.setTotalAmount(Duration.getInstance(16, TimeUnit.HOURS));

        assignment.set(AssignmentField.RAW_TIMEPHASED_ACTUAL_REGULAR_WORK, List.of(actualDay1));
        assignment.set(AssignmentField.RAW_TIMEPHASED_REMAINING_REGULAR_WORK, List.of(remainingDays));

        Path mspdiXml = tempDir.resolve("TienDoPhanThan.xml");
        MSPDIWriter writer = new MSPDIWriter();
        writer.setWriteTimephasedData(true);
        try (OutputStream os = Files.newOutputStream(mspdiXml)) {
            writer.write(source, os);
        }

        ParseResult parsed = parserService.parseFile(mspdiXml);

        assertTrue(parsed.errors().isEmpty(), "Expected no errors, got: " + parsed.errors());
        assertEquals("Tien Do Thi Cong Phan Than", parsed.project().name());
        assertTrue(parsed.tasks().size() >= 2);
        assertEquals(1, parsed.relations().size());
        assertEquals("FS", parsed.relations().get(0).type());
        assertEquals(1, parsed.resources().size());
        assertEquals("Doi Be Tong 01", parsed.resources().get(0).name());
        assertEquals(1, parsed.assignments().size());
        assertEquals(1, parsed.timephasedData().size(), "Timephased data written by MSPDIWriter should be extracted");
        assertFalse(parsed.timephasedData().get(0).rawSegments().isEmpty());
        assertFalse(parsed.timephasedData().get(0).dailyDistribution().isEmpty());
    }
}
