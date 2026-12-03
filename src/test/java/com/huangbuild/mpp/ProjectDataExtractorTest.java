package com.huangbuild.mpp;

import com.fasterxml.jackson.databind.JsonNode;
import com.huangbuild.mpp.io.JsonOutputWriter;
import com.huangbuild.mpp.model.AssignmentData;
import com.huangbuild.mpp.model.ParseResult;
import com.huangbuild.mpp.model.RelationData;
import com.huangbuild.mpp.model.ResourceData;
import com.huangbuild.mpp.model.TaskData;
import com.huangbuild.mpp.model.TimephasedAssignmentData;
import com.huangbuild.mpp.parser.ProjectDataExtractor;
import org.junit.jupiter.api.Test;
import org.mpxj.AssignmentField;
import org.mpxj.Availability;
import org.mpxj.Duration;
import org.mpxj.LocalDateTimeRange;
import org.mpxj.ProjectCalendar;
import org.mpxj.ProjectCalendarException;
import org.mpxj.ProjectFile;
import org.mpxj.ProjectProperties;
import org.mpxj.Relation;
import org.mpxj.RelationType;
import org.mpxj.Resource;
import org.mpxj.ResourceAssignment;
import org.mpxj.ResourceField;
import org.mpxj.ResourceType;
import org.mpxj.Task;
import org.mpxj.TimeUnit;
import org.mpxj.TimephasedCost;
import org.mpxj.TimephasedWork;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class ProjectDataExtractorTest {

    private final ProjectDataExtractor extractor = new ProjectDataExtractor();
    private final JsonOutputWriter jsonWriter = new JsonOutputWriter();

    @Test
    void shouldExtractFullProjectWithMultiLevelWbsRelationsResourcesAndTimephased() throws Exception {
        ProjectFile file = new ProjectFile();

        // Section A: Project properties & Calendar
        ProjectCalendar standardCal = file.addDefaultBaseCalendar();
        standardCal.setName("Lich Chuan Cong Truong");
        ProjectCalendarException holiday = standardCal.addCalendarException(LocalDate.of(2026, 4, 30));
        holiday.setName("Le 30/4");
        file.setDefaultCalendar(standardCal);

        ProjectProperties props = file.getProjectProperties();
        props.setProjectTitle("Du An Cao Oc Huang Tower");
        props.setStartDate(LocalDateTime.of(2026, 3, 2, 8, 0));
        props.setFinishDate(LocalDateTime.of(2026, 5, 29, 17, 0));
        props.setStatusDate(LocalDateTime.of(2026, 3, 15, 17, 0));
        props.setAuthor("Ky su Huang");
        props.setCompany("Huang Build");

        // Section B: Multi-level WBS (Level 0 -> Level 1 -> Level 2 -> Level 3 + Milestone)
        Task rootSummary = file.addTask();
        rootSummary.setID(0);
        rootSummary.setUniqueID(100);
        rootSummary.setName("Du An Cao Oc Huang Tower");
        rootSummary.setWBS("0");
        rootSummary.setOutlineLevel(0);
        rootSummary.setSummary(true);

        Task phase1 = rootSummary.addTask();
        phase1.setID(1);
        phase1.setUniqueID(101);
        phase1.setName("Phan Mong");
        phase1.setWBS("1");
        phase1.setOutlineLevel(1);
        phase1.setSummary(true);

        Task package11 = phase1.addTask();
        package11.setID(2);
        package11.setUniqueID(102);
        package11.setName("Cong Tac Dat");
        package11.setWBS("1.1");
        package11.setOutlineLevel(2);
        package11.setSummary(true);

        Task excavate = package11.addTask();
        excavate.setID(3);
        excavate.setUniqueID(103);
        excavate.setName("Dao dat ho mong");
        excavate.setWBS("1.1.1");
        excavate.setOutlineLevel(3);
        excavate.setStart(LocalDateTime.of(2026, 3, 2, 8, 0));
        excavate.setFinish(LocalDateTime.of(2026, 3, 6, 17, 0));
        excavate.setDuration(Duration.getInstance(5, TimeUnit.DAYS));
        excavate.setActualStart(LocalDateTime.of(2026, 3, 2, 8, 0));
        excavate.setActualFinish(LocalDateTime.of(2026, 3, 6, 17, 0));
        excavate.setPercentageComplete(100);
        excavate.setPhysicalPercentComplete(100);
        excavate.setBaselineStart(LocalDateTime.of(2026, 3, 2, 8, 0));
        excavate.setBaselineFinish(LocalDateTime.of(2026, 3, 5, 17, 0));
        excavate.setWork(Duration.getInstance(40, TimeUnit.HOURS));
        excavate.setActualWork(Duration.getInstance(40, TimeUnit.HOURS));
        excavate.setRemainingWork(Duration.getInstance(0, TimeUnit.HOURS));
        excavate.setBaselineWork(Duration.getInstance(32, TimeUnit.HOURS));

        Task concrete = package11.addTask();
        concrete.setID(4);
        concrete.setUniqueID(104);
        concrete.setName("Do be tong lot");
        concrete.setWBS("1.1.2");
        concrete.setOutlineLevel(3);
        concrete.setStart(LocalDateTime.of(2026, 3, 9, 8, 0));
        concrete.setFinish(LocalDateTime.of(2026, 3, 11, 17, 0));
        concrete.setDuration(Duration.getInstance(3, TimeUnit.DAYS));
        concrete.setPercentageComplete(50);
        concrete.setPhysicalPercentComplete(45);
        concrete.setBaselineStart(LocalDateTime.of(2026, 3, 9, 8, 0));
        concrete.setBaselineFinish(LocalDateTime.of(2026, 3, 11, 17, 0));

        Task rebar = package11.addTask();
        rebar.setID(5);
        rebar.setUniqueID(105);
        rebar.setName("Gia cong cot thep mong");
        rebar.setWBS("1.1.3");
        rebar.setOutlineLevel(3);
        rebar.setStart(LocalDateTime.of(2026, 3, 10, 8, 0));
        rebar.setFinish(LocalDateTime.of(2026, 3, 13, 17, 0));
        rebar.setDuration(Duration.getInstance(4, TimeUnit.DAYS));

        Task handoverMilestone = phase1.addTask();
        handoverMilestone.setID(6);
        handoverMilestone.setUniqueID(106);
        handoverMilestone.setName("Nghiem thu phan mong");
        handoverMilestone.setWBS("1.2");
        handoverMilestone.setOutlineLevel(2);
        handoverMilestone.setStart(LocalDateTime.of(2026, 3, 13, 17, 0));
        handoverMilestone.setFinish(LocalDateTime.of(2026, 3, 13, 17, 0));
        handoverMilestone.setDuration(Duration.getInstance(0, TimeUnit.DAYS));
        handoverMilestone.setMilestone(true);

        // Blank/null separator row (common in MS Project)
        Task blankRow = file.addTask();
        blankRow.setNull(true);

        // Section C: All 4 Relation types (FS, SS, FF, SF) with lag
        concrete.addPredecessor(new Relation.Builder()
                .predecessorTask(excavate)
                .type(RelationType.FINISH_START)
                .lag(Duration.getInstance(1, TimeUnit.DAYS)));

        rebar.addPredecessor(new Relation.Builder()
                .predecessorTask(concrete)
                .type(RelationType.START_START)
                .lag(Duration.getInstance(8, TimeUnit.HOURS)));

        handoverMilestone.addPredecessor(new Relation.Builder()
                .predecessorTask(rebar)
                .type(RelationType.FINISH_FINISH)
                .lag(Duration.getInstance(0, TimeUnit.DAYS)));

        handoverMilestone.addPredecessor(new Relation.Builder()
                .predecessorTask(concrete)
                .type(RelationType.START_FINISH)
                .lag(Duration.getInstance(-2, TimeUnit.HOURS)));

        // Section D: Resources (Work labor, Equipment/Machinery, Material)
        Resource worker = file.addResource();
        worker.setID(1);
        worker.setUniqueID(201);
        worker.setName("To Cong Nhan Dao Dat");
        worker.setType(ResourceType.WORK);
        worker.setGroup("Nhan luc");
        worker.getAvailability().add(new Availability(
                LocalDateTime.of(2026, 1, 1, 0, 0),
                LocalDateTime.of(2027, 1, 1, 0, 0),
                200
        ));
        worker.setWork(Duration.getInstance(40, TimeUnit.HOURS));
        worker.setActualWork(Duration.getInstance(40, TimeUnit.HOURS));
        worker.setRemainingWork(Duration.getInstance(0, TimeUnit.HOURS));
        worker.setBaselineWork(Duration.getInstance(32, TimeUnit.HOURS));

        Resource excavator = file.addResource();
        excavator.setID(2);
        excavator.setUniqueID(202);
        excavator.setName("May Dao 0.8m3");
        excavator.setType(ResourceType.NON_LABOR);
        excavator.setGroup("May thi cong");
        excavator.getAvailability().add(new Availability(
                LocalDateTime.of(2026, 1, 1, 0, 0),
                LocalDateTime.of(2027, 1, 1, 0, 0),
                100
        ));

        Resource concreteMat = file.addResource();
        concreteMat.setID(3);
        concreteMat.setUniqueID(203);
        concreteMat.setName("Be tong M250");
        concreteMat.setType(ResourceType.MATERIAL);
        concreteMat.set(ResourceField.MATERIAL_LABEL, "m3");

        // Resource Assignments
        ResourceAssignment a1 = excavate.addResourceAssignment(worker);
        a1.setUniqueID(301);
        a1.setUnits(100);
        a1.setStart(LocalDateTime.of(2026, 3, 2, 8, 0));
        a1.setFinish(LocalDateTime.of(2026, 3, 3, 17, 0));
        a1.setWork(Duration.getInstance(16, TimeUnit.HOURS));
        a1.setActualWork(Duration.getInstance(8, TimeUnit.HOURS));
        a1.setRemainingWork(Duration.getInstance(8, TimeUnit.HOURS));
        a1.setBaselineWork(Duration.getInstance(16, TimeUnit.HOURS));

        // Section E: Timephased Work & Cost on assignment a1
        TimephasedWork actualDay1 = new TimephasedWork();
        actualDay1.setStart(LocalDateTime.of(2026, 3, 2, 8, 0));
        actualDay1.setFinish(LocalDateTime.of(2026, 3, 2, 17, 0));
        actualDay1.setAmountPerHour(Duration.getInstance(1, TimeUnit.HOURS));
        actualDay1.setTotalAmount(Duration.getInstance(8, TimeUnit.HOURS));

        TimephasedWork remainingDay2 = new TimephasedWork();
        remainingDay2.setStart(LocalDateTime.of(2026, 3, 3, 8, 0));
        remainingDay2.setFinish(LocalDateTime.of(2026, 3, 3, 17, 0));
        remainingDay2.setAmountPerHour(Duration.getInstance(1, TimeUnit.HOURS));
        remainingDay2.setTotalAmount(Duration.getInstance(8, TimeUnit.HOURS));

        TimephasedCost actualCostDay1 = new TimephasedCost();
        actualCostDay1.setStart(LocalDateTime.of(2026, 3, 2, 8, 0));
        actualCostDay1.setFinish(LocalDateTime.of(2026, 3, 2, 17, 0));
        actualCostDay1.setAmountPerHour(150000.0);
        actualCostDay1.setTotalAmount(1200000.0);

        a1.set(AssignmentField.RAW_TIMEPHASED_ACTUAL_REGULAR_WORK, List.of(actualDay1));
        a1.set(AssignmentField.RAW_TIMEPHASED_REMAINING_REGULAR_WORK, List.of(remainingDay2));
        a1.set(AssignmentField.RAW_TIMEPHASED_ACTUAL_COST, List.of(actualCostDay1));

        ResourceAssignment a2 = excavate.addResourceAssignment(excavator);
        a2.setUniqueID(302);
        a2.setUnits(100);
        a2.setWork(Duration.getInstance(16, TimeUnit.HOURS));
        a2.setActualWork(Duration.getInstance(16, TimeUnit.HOURS));
        a2.setRemainingWork(Duration.getInstance(0, TimeUnit.HOURS));

        // Execute extraction
        ParseResult result = extractor.extract(file, "TienDo.mpp");

        assertTrue(result.errors().isEmpty(), "Should have no errors");
        assertNotNull(result.project());
        assertEquals("Du An Cao Oc Huang Tower", result.project().name());
        assertEquals(LocalDateTime.of(2026, 3, 2, 8, 0), result.project().startDate());
        assertEquals(LocalDateTime.of(2026, 5, 29, 17, 0), result.project().finishDate());
        assertEquals(LocalDateTime.of(2026, 3, 15, 17, 0), result.project().statusDate());
        assertNotNull(result.project().defaultCalendar());
        assertEquals("Lich Chuan Cong Truong", result.project().defaultCalendar().name());
        assertTrue(result.project().defaultCalendar().workingDays().contains(DayOfWeek.MONDAY.name()));
        assertEquals(1, result.project().defaultCalendar().exceptions().size());
        assertEquals("Le 30/4", result.project().defaultCalendar().exceptions().get(0).name());

        // Verify WBS & Hierarchy (blank null task skipped)
        assertEquals(7, result.tasks().size());
        assertTrue(result.warnings().stream().anyMatch(w -> w.contains("null task rows")));

        Map<Integer, TaskData> taskByUid = result.tasks().stream()
                .collect(Collectors.toMap(TaskData::uniqueId, Function.identity()));

        TaskData rootDto = taskByUid.get(100);
        assertTrue(rootDto.summary());
        assertFalse(rootDto.milestone());
        assertEquals(0, rootDto.outlineLevel());
        assertNull(rootDto.parentTaskUniqueId());
        assertEquals(List.of(101), rootDto.childTaskUniqueIds());

        TaskData phase1Dto = taskByUid.get(101);
        assertEquals(100, phase1Dto.parentTaskUniqueId());
        assertEquals(List.of(102, 106), phase1Dto.childTaskUniqueIds());
        assertEquals("1", phase1Dto.wbs());

        TaskData excavateDto = taskByUid.get(103);
        assertEquals("1.1.1", excavateDto.wbs());
        assertEquals(3, excavateDto.outlineLevel());
        assertEquals(102, excavateDto.parentTaskUniqueId());
        assertTrue(excavateDto.childTaskUniqueIds().isEmpty());
        assertEquals(100.0, excavateDto.percentComplete());
        assertEquals(100.0, excavateDto.physicalPercentComplete());
        assertEquals(LocalDateTime.of(2026, 3, 2, 8, 0), excavateDto.actualStart());
        assertEquals(LocalDateTime.of(2026, 3, 5, 17, 0), excavateDto.baselineFinish());
        assertEquals(5.0, excavateDto.duration().value());

        TaskData milestoneDto = taskByUid.get(106);
        assertTrue(milestoneDto.milestone());
        assertFalse(milestoneDto.summary());

        // Verify Relations (FS, SS, FF, SF + lags)
        assertEquals(4, result.relations().size());
        Map<String, RelationData> relByType = result.relations().stream()
                .collect(Collectors.toMap(RelationData::type, Function.identity()));
        assertEquals(103, relByType.get("FS").predecessorTaskUniqueId());
        assertEquals(104, relByType.get("FS").successorTaskUniqueId());
        assertEquals(1.0, relByType.get("FS").lag().value());

        assertEquals(104, relByType.get("SS").predecessorTaskUniqueId());
        assertEquals(105, relByType.get("SS").successorTaskUniqueId());
        assertEquals(8.0, relByType.get("SS").lag().value());

        assertEquals(105, relByType.get("FF").predecessorTaskUniqueId());
        assertEquals(106, relByType.get("FF").successorTaskUniqueId());

        assertEquals(104, relByType.get("SF").predecessorTaskUniqueId());
        assertEquals(106, relByType.get("SF").successorTaskUniqueId());
        assertEquals(-2.0, relByType.get("SF").lag().value());

        // Verify Resources & Assignments
        assertEquals(3, result.resources().size());
        Map<Integer, ResourceData> resByUid = result.resources().stream()
                .collect(Collectors.toMap(ResourceData::uniqueId, Function.identity()));
        assertEquals("WORK", resByUid.get(201).type());
        assertEquals("NON_LABOR", resByUid.get(202).type());
        assertEquals("MATERIAL", resByUid.get(203).type());
        assertEquals("m3", resByUid.get(203).materialLabel());
        assertEquals(32.0, resByUid.get(201).baselineWork().value());

        assertEquals(2, result.assignments().size());
        AssignmentData a1Dto = result.assignments().stream()
                .filter(a -> Integer.valueOf(301).equals(a.uniqueId()))
                .findFirst()
                .orElseThrow();
        assertEquals(103, a1Dto.taskUniqueId());
        assertEquals(201, a1Dto.resourceUniqueId());
        assertEquals(100.0, a1Dto.units());
        assertEquals(16.0, a1Dto.work().value());
        assertEquals(8.0, a1Dto.actualWork().value());
        assertEquals(8.0, a1Dto.remainingWork().value());
        assertEquals(16.0, a1Dto.baselineWork().value());

        // Verify Timephased Data (only assignment a1 has raw timephased data; a2 is not fabricated)
        assertEquals(1, result.timephasedData().size());
        TimephasedAssignmentData tp = result.timephasedData().get(0);
        assertEquals(301, tp.assignmentUniqueId());
        assertEquals("WORK", tp.resourceType());
        assertEquals(3, tp.rawSegments().size());
        assertFalse(tp.dailyDistribution().isEmpty(), "Daily distribution should be sliced by MPXJ");

        // Verify JSON serialization & ISO 8601 date strings
        String json = jsonWriter.toJson(result);
        JsonNode root = jsonWriter.getObjectMapper().readTree(json);
        assertTrue(root.has("project"));
        assertTrue(root.has("tasks"));
        assertTrue(root.has("relations"));
        assertTrue(root.has("resources"));
        assertTrue(root.has("assignments"));
        assertTrue(root.has("timephasedData"));
        assertTrue(root.has("warnings"));
        assertTrue(root.has("errors"));
        assertEquals("2026-03-02T08:00:00", root.get("project").get("startDate").asText());
        assertEquals("2026-03-15T17:00:00", root.get("project").get("statusDate").asText());
    }

    @Test
    void shouldHandleProjectWithoutBaselineResourcesStatusDateOrTimephasedWithoutFabricatingData() throws Exception {
        ProjectFile minimalFile = new ProjectFile();
        // No ProjectTitle, no StatusDate, no Resources, no Assignments, no Relations, no Baseline

        Task task = minimalFile.addTask();
        task.setID(1);
        task.setUniqueID(1);
        task.setName("Cong viec toi gian");
        task.setStart(LocalDateTime.of(2026, 6, 1, 8, 0));
        task.setFinish(LocalDateTime.of(2026, 6, 3, 17, 0));

        ParseResult result = extractor.extract(minimalFile, "Minimal.mpp");

        assertTrue(result.errors().isEmpty());
        assertNotNull(result.project());
        assertNull(result.project().name());
        assertNull(result.project().statusDate());
        assertNull(result.project().defaultCalendar());
        assertTrue(result.project().calendars().isEmpty());

        assertEquals(1, result.tasks().size());
        TaskData t = result.tasks().get(0);
        assertEquals("Cong viec toi gian", t.name());
        assertNull(t.baselineStart());
        assertNull(t.baselineFinish());
        assertNull(t.baselineDuration());
        assertNull(t.actualStart());
        assertNull(t.actualFinish());
        assertNull(t.physicalPercentComplete());
        assertTrue(t.childTaskUniqueIds().isEmpty());

        assertTrue(result.relations().isEmpty());
        assertTrue(result.resources().isEmpty());
        assertTrue(result.assignments().isEmpty());
        assertTrue(result.timephasedData().isEmpty());

        // Verify null fields remain explicitly present in JSON (not silently omitted or fabricated)
        String json = jsonWriter.toJson(result);
        JsonNode root = jsonWriter.getObjectMapper().readTree(json);
        assertTrue(root.get("project").get("statusDate").isNull());
        assertTrue(root.get("tasks").get(0).get("baselineStart").isNull());
        assertTrue(root.get("tasks").get(0).get("baselineFinish").isNull());
        assertEquals(0, root.get("resources").size());
        assertEquals(0, root.get("assignments").size());
        assertEquals(0, root.get("timephasedData").size());
    }

    @Test
    void shouldExtractMaterialTimephasedAllocationWhenPresent() {
        ProjectFile file = new ProjectFile();
        ProjectCalendar cal = file.addDefaultBaseCalendar();
        file.setDefaultCalendar(cal);

        Task concreteTask = file.addTask();
        concreteTask.setID(1);
        concreteTask.setUniqueID(1);
        concreteTask.setName("Do be tong dam san");
        concreteTask.setStart(LocalDateTime.of(2026, 4, 6, 8, 0));
        concreteTask.setFinish(LocalDateTime.of(2026, 4, 7, 17, 0));
        concreteTask.setDuration(Duration.getInstance(2, TimeUnit.DAYS));

        Resource concrete = file.addResource();
        concrete.setID(1);
        concrete.setUniqueID(10);
        concrete.setName("Be tong thuong pham M300");
        concrete.setType(ResourceType.MATERIAL);
        concrete.set(ResourceField.MATERIAL_LABEL, "m3");

        ResourceAssignment assignment = concreteTask.addResourceAssignment(concrete);
        assignment.setUniqueID(50);
        assignment.setStart(LocalDateTime.of(2026, 4, 6, 8, 0));
        assignment.setFinish(LocalDateTime.of(2026, 4, 7, 17, 0));
        assignment.setUnits(100);
        assignment.setWork(Duration.getInstance(120, TimeUnit.HOURS));

        TimephasedWork planned = new TimephasedWork();
        planned.setStart(LocalDateTime.of(2026, 4, 6, 8, 0));
        planned.setFinish(LocalDateTime.of(2026, 4, 7, 17, 0));
        planned.setAmountPerHour(Duration.getInstance(7.5, TimeUnit.HOURS));
        planned.setTotalAmount(Duration.getInstance(120, TimeUnit.HOURS));
        assignment.set(AssignmentField.RAW_TIMEPHASED_REMAINING_REGULAR_WORK, List.of(planned));

        ParseResult result = extractor.extract(file, "VatTu.mpp");

        assertTrue(result.errors().isEmpty());
        assertEquals(1, result.timephasedData().size());
        TimephasedAssignmentData tp = result.timephasedData().get(0);
        assertEquals("MATERIAL", tp.resourceType());
        assertEquals("m3", tp.materialLabel());
        assertEquals(1, tp.rawSegments().size());
        assertFalse(tp.dailyDistribution().isEmpty());
    }

    @Test
    void shouldFilterHiddenMsProjectUnassignedSentinelResourceAndPlaceholderAssignments() {
        ProjectFile file = new ProjectFile();
        Task task = file.addTask();
        task.setID(1);
        task.setUniqueID(1);
        task.setName("Cong tac chua gan nguon luc");
        task.setStart(LocalDateTime.of(2026, 5, 1, 8, 0));
        task.setFinish(LocalDateTime.of(2026, 5, 2, 17, 0));

        // Simulate Microsoft Project internal Unassigned Resource (UniqueID=0, name=null)
        Resource hiddenSentinel = file.addResource();
        hiddenSentinel.setID(0);
        hiddenSentinel.setUniqueID(0);
        hiddenSentinel.setName(null);

        // Simulate Microsoft Project internal unassigned assignment placeholder
        ResourceAssignment placeholder = task.addResourceAssignment((Resource) null);
        placeholder.setUniqueID(999);
        placeholder.setWork(Duration.getInstance(8, TimeUnit.HOURS));

        ParseResult result = extractor.extract(file, "Unassigned.mpp");

        assertTrue(result.errors().isEmpty());
        assertTrue(result.resources().isEmpty(), "Hidden UniqueID=0 unnamed resource must be filtered");
        assertTrue(result.assignments().isEmpty(), "Unassigned placeholder assignment must be filtered");
        assertTrue(result.timephasedData().isEmpty(), "Unassigned placeholder timephased must be filtered");
        assertTrue(result.warnings().stream().anyMatch(w -> w.contains("Unassigned Resource")));
        assertTrue(result.warnings().stream().anyMatch(w -> w.contains("unassigned placeholder")));
    }
}
