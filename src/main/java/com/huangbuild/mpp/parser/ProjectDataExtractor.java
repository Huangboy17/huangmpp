package com.huangbuild.mpp.parser;

import com.huangbuild.mpp.model.AssignmentData;
import com.huangbuild.mpp.model.CalendarData;
import com.huangbuild.mpp.model.DurationData;
import com.huangbuild.mpp.model.ParseResult;
import com.huangbuild.mpp.model.ProjectData;
import com.huangbuild.mpp.model.RelationData;
import com.huangbuild.mpp.model.ResourceData;
import com.huangbuild.mpp.model.TaskData;
import com.huangbuild.mpp.model.TimephasedAssignmentData;
import org.mpxj.LocalTimeRange;
import org.mpxj.ProjectCalendar;
import org.mpxj.ProjectCalendarException;
import org.mpxj.ProjectCalendarHours;
import org.mpxj.ProjectFile;
import org.mpxj.ProjectProperties;
import org.mpxj.Relation;
import org.mpxj.RelationType;
import org.mpxj.Resource;
import org.mpxj.ResourceAssignment;
import org.mpxj.Task;

import java.time.DayOfWeek;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure extractor converting an MPXJ {@link ProjectFile} into a normalized {@link ParseResult}.
 * Follows the strict rule of never fabricating or inferring data absent from the source file.
 */
public final class ProjectDataExtractor {

    public static final String PARSER_NAME = "HuangMPPParser";
    public static final String PARSER_VERSION = "1.0.0";
    public static final String FALLBACK_MPXJ_VERSION = "16.11.0";

    private final TimephasedExtractor timephasedExtractor;

    public ProjectDataExtractor() {
        this(new TimephasedExtractor());
    }

    public ProjectDataExtractor(TimephasedExtractor timephasedExtractor) {
        this.timephasedExtractor = timephasedExtractor;
    }

    public ParseResult extract(ProjectFile projectFile, String sourceFile) {
        return extract(projectFile, sourceFile, List.of());
    }

    public ParseResult extract(ProjectFile projectFile, String sourceFile, List<String> initialWarnings) {
        return extract(projectFile, sourceFile, initialWarnings, true);
    }

    public ParseResult extract(
            ProjectFile projectFile,
            String sourceFile,
            List<String> initialWarnings,
            boolean includeTimephased
    ) {
        List<String> warnings = new ArrayList<>(initialWarnings != null ? initialWarnings : List.of());
        List<String> errors = new ArrayList<>();

        if (projectFile == null) {
            errors.add("Khong co du lieu ProjectFile de trich xuat.");
            return new ParseResult(
                    buildMetadata(sourceFile),
                    null,
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    warnings,
                    errors
            );
        }

        // Surface MPXJ's own non-fatal ignored read errors as warnings
        List<Exception> ignoredErrors = projectFile.getIgnoredErrors();
        if (ignoredErrors != null) {
            for (Exception ignored : ignoredErrors) {
                if (ignored != null) {
                    warnings.add("MPXJ canh bao khi doc file: "
                            + ignored.getClass().getSimpleName() + " - " + ignored.getMessage());
                }
            }
        }

        ProjectData projectData = extractProject(projectFile);
        List<TaskData> tasks = extractTasks(projectFile, warnings);
        List<RelationData> relations = extractRelations(projectFile, warnings);
        List<ResourceData> resources = extractResources(projectFile, warnings);
        List<AssignmentData> assignments = extractAssignments(projectFile, warnings);
        List<TimephasedAssignmentData> timephasedData = includeTimephased
                ? timephasedExtractor.extract(projectFile, warnings)
                : List.of();

        return new ParseResult(
                buildMetadata(sourceFile),
                projectData,
                tasks,
                relations,
                resources,
                assignments,
                timephasedData,
                warnings,
                errors
        );
    }

    public static ParseResult.ParserMetadata buildMetadata(String sourceFile) {
        return new ParseResult.ParserMetadata(
                PARSER_NAME,
                PARSER_VERSION,
                resolveMpxjVersion(),
                sourceFile,
                OffsetDateTime.now()
        );
    }

    public static String resolveMpxjVersion() {
        Package pkg = ProjectFile.class.getPackage();
        if (pkg != null && pkg.getImplementationVersion() != null && !pkg.getImplementationVersion().isBlank()) {
            return pkg.getImplementationVersion();
        }
        return FALLBACK_MPXJ_VERSION;
    }

    private ProjectData extractProject(ProjectFile projectFile) {
        ProjectProperties props = projectFile.getProjectProperties();
        ProjectCalendar defaultCal = projectFile.getDefaultCalendar();
        if (defaultCal == null && props != null) {
            defaultCal = props.getDefaultCalendar();
        }

        List<CalendarData> calendars = new ArrayList<>();
        if (projectFile.getCalendars() != null) {
            for (ProjectCalendar cal : projectFile.getCalendars()) {
                if (cal != null) {
                    calendars.add(extractCalendar(cal));
                }
            }
        }

        String projectTitle = props != null ? emptyToNull(props.getProjectTitle()) : null;
        String propName = props != null ? emptyToNull(props.getName()) : null;
        String effectiveName = projectTitle != null ? projectTitle : propName;

        return new ProjectData(
                effectiveName,
                projectTitle,
                props != null ? props.getStartDate() : null,
                props != null ? props.getFinishDate() : null,
                props != null ? props.getStatusDate() : null,
                props != null ? props.getCurrentDate() : null,
                props != null ? props.getCreationDate() : null,
                props != null ? props.getLastSaved() : null,
                props != null && props.getScheduleFrom() != null ? props.getScheduleFrom().name() : null,
                props != null ? emptyToNull(props.getAuthor()) : null,
                props != null ? emptyToNull(props.getCompany()) : null,
                props != null ? emptyToNull(props.getManager()) : null,
                props != null ? emptyToNull(props.getFileType()) : null,
                props != null ? emptyToNull(props.getFileApplication()) : null,
                props != null ? props.getMinutesPerDay() : null,
                props != null ? props.getMinutesPerWeek() : null,
                props != null ? props.getDaysPerMonth() : null,
                defaultCal != null ? extractCalendar(defaultCal) : null,
                calendars
        );
    }

    private CalendarData extractCalendar(ProjectCalendar calendar) {
        List<String> workingDays = new ArrayList<>();
        Map<String, List<CalendarData.WorkingHoursRange>> hoursByDay = new LinkedHashMap<>();

        for (DayOfWeek day : DayOfWeek.values()) {
            if (calendar.isWorkingDay(day)) {
                workingDays.add(day.name());
            }
            ProjectCalendarHours hours = calendar.getHours(day);
            if (hours != null && !hours.isEmpty()) {
                List<CalendarData.WorkingHoursRange> ranges = new ArrayList<>();
                for (LocalTimeRange range : hours) {
                    if (range != null && range.getStart() != null && range.getEnd() != null) {
                        ranges.add(new CalendarData.WorkingHoursRange(range.getStart(), range.getEnd()));
                    }
                }
                if (!ranges.isEmpty()) {
                    hoursByDay.put(day.name(), ranges);
                }
            }
        }

        List<CalendarData.CalendarExceptionData> exceptions = new ArrayList<>();
        if (calendar.getCalendarExceptions() != null) {
            for (ProjectCalendarException ex : calendar.getCalendarExceptions()) {
                if (ex != null) {
                    exceptions.add(new CalendarData.CalendarExceptionData(
                            emptyToNull(ex.getName()),
                            ex.getFromDate(),
                            ex.getToDate(),
                            ex.getWorking()
                    ));
                }
            }
        }

        return new CalendarData(
                calendar.getUniqueID(),
                emptyToNull(calendar.getName()),
                calendar.getType() != null ? calendar.getType().name() : null,
                calendar.getDefault(),
                calendar.isDerived(),
                calendar.getParentUniqueID(),
                calendar.getMinutesPerDay(),
                calendar.getMinutesPerWeek(),
                calendar.getDaysPerMonth(),
                workingDays,
                hoursByDay,
                exceptions
        );
    }

    private List<TaskData> extractTasks(ProjectFile projectFile, List<String> warnings) {
        List<TaskData> tasks = new ArrayList<>();
        if (projectFile.getTasks() == null) {
            return tasks;
        }

        int skippedNullTasks = 0;
        for (Task task : projectFile.getTasks()) {
            if (task == null) {
                continue;
            }
            if (task.getNull()) {
                skippedNullTasks++;
                continue;
            }

            Task parent = task.getParentTask();
            List<Integer> childUniqueIds = new ArrayList<>();
            List<Integer> childIds = new ArrayList<>();
            List<Task> childTasks = task.getChildTasks();
            if (childTasks != null) {
                for (Task child : childTasks) {
                    if (child != null && !child.getNull()) {
                        if (child.getUniqueID() != null) {
                            childUniqueIds.add(child.getUniqueID());
                        }
                        if (child.getID() != null) {
                            childIds.add(child.getID());
                        }
                    }
                }
            }

            tasks.add(new TaskData(
                    task.getID(),
                    task.getUniqueID(),
                    emptyToNull(task.getWBS()),
                    task.getOutlineLevel(),
                    emptyToNull(task.getOutlineNumber()),
                    emptyToNull(task.getName()),
                    task.getStart(),
                    task.getFinish(),
                    DurationData.from(task.getDuration()),
                    task.getActualStart(),
                    task.getActualFinish(),
                    toDouble(task.getPercentageComplete()),
                    toDouble(task.getPhysicalPercentComplete()),
                    task.getBaselineStart(),
                    task.getBaselineFinish(),
                    DurationData.from(task.getBaselineDuration()),
                    task.getSummary(),
                    task.getMilestone(),
                    parent != null ? parent.getUniqueID() : null,
                    parent != null ? parent.getID() : null,
                    childUniqueIds,
                    childIds,
                    DurationData.from(task.getWork()),
                    DurationData.from(task.getActualWork()),
                    DurationData.from(task.getRemainingWork()),
                    DurationData.from(task.getBaselineWork()),
                    task.getCalendar() != null ? emptyToNull(task.getCalendar().getName()) : null,
                    task.getCritical(),
                    task.getActive(),
                    emptyToNull(task.getNotes())
            ));
        }

        if (skippedNullTasks > 0) {
            warnings.add("Da bo qua " + skippedNullTasks + " dong cong viec trong (null task rows) trong file MPP.");
        }

        return tasks;
    }

    private List<RelationData> extractRelations(ProjectFile projectFile, List<String> warnings) {
        List<RelationData> relations = new ArrayList<>();
        if (projectFile.getRelations() == null) {
            return relations;
        }

        for (Relation relation : projectFile.getRelations()) {
            if (relation == null) {
                continue;
            }
            Task predecessor = relation.getPredecessorTask();
            Task successor = relation.getSuccessorTask();
            if (predecessor == null || successor == null) {
                warnings.add("Phat hien quan he cong viec khong day du (uniqueId="
                        + relation.getUniqueID() + "), van ghi nhan voi gia tri null tuong ung.");
            }

            RelationType relType = relation.getType();
            relations.add(new RelationData(
                    relation.getUniqueID(),
                    predecessor != null ? predecessor.getUniqueID() : null,
                    predecessor != null ? predecessor.getID() : null,
                    predecessor != null ? emptyToNull(predecessor.getName()) : null,
                    successor != null ? successor.getUniqueID() : null,
                    successor != null ? successor.getID() : null,
                    successor != null ? emptyToNull(successor.getName()) : null,
                    mapRelationCode(relType),
                    relType != null ? relType.name() : null,
                    DurationData.from(relation.getLag()),
                    relation.getDriving()
            ));
        }

        return relations;
    }

    private List<ResourceData> extractResources(ProjectFile projectFile, List<String> warnings) {
        List<ResourceData> resources = new ArrayList<>();
        if (projectFile.getResources() == null) {
            return resources;
        }

        int skippedNullResources = 0;
        int skippedUnassignedSentinel = 0;
        for (Resource resource : projectFile.getResources()) {
            if (resource == null) {
                continue;
            }
            if (resource.getNull()) {
                skippedNullResources++;
                continue;
            }
            // Microsoft Project stores a hidden internal "Unassigned" placeholder resource at UniqueID=0 with null name
            if (isUnassignedSentinelResource(resource)) {
                skippedUnassignedSentinel++;
                continue;
            }

            resources.add(new ResourceData(
                    resource.getID(),
                    resource.getUniqueID(),
                    emptyToNull(resource.getName()),
                    resource.getType() != null ? resource.getType().name() : null,
                    emptyToNull(resource.getGroup()),
                    emptyToNull(resource.getCode()),
                    emptyToNull(resource.getMaterialLabel()),
                    toDouble(resource.getMaxUnits()),
                    resource.getCalendar() != null ? emptyToNull(resource.getCalendar().getName()) : null,
                    DurationData.from(resource.getWork()),
                    DurationData.from(resource.getActualWork()),
                    DurationData.from(resource.getRemainingWork()),
                    DurationData.from(resource.getBaselineWork())
            ));
        }

        if (skippedNullResources > 0) {
            warnings.add("Da bo qua " + skippedNullResources + " dong nguon luc trong (null resource rows) trong file MPP.");
        }
        if (skippedUnassignedSentinel > 0) {
            warnings.add("Da bo qua " + skippedUnassignedSentinel
                    + " nguon luc an noi bo (Unassigned Resource UniqueID=0) cua Microsoft Project.");
        }

        return resources;
    }

    private List<AssignmentData> extractAssignments(ProjectFile projectFile, List<String> warnings) {
        List<AssignmentData> assignments = new ArrayList<>();
        if (projectFile.getResourceAssignments() == null) {
            return assignments;
        }

        int skippedUnassigned = 0;
        for (ResourceAssignment assignment : projectFile.getResourceAssignments()) {
            if (assignment == null) {
                continue;
            }
            if (isUnassignedPlaceholder(assignment)) {
                skippedUnassigned++;
                continue;
            }
            Task task = assignment.getTask();
            Resource resource = assignment.getResource();

            assignments.add(new AssignmentData(
                    assignment.getUniqueID(),
                    assignment.getTaskUniqueID(),
                    task != null ? task.getID() : null,
                    task != null ? emptyToNull(task.getName()) : null,
                    assignment.getResourceUniqueID(),
                    resource != null ? resource.getID() : null,
                    resource != null ? emptyToNull(resource.getName()) : null,
                    resource != null && resource.getType() != null ? resource.getType().name() : null,
                    toDouble(assignment.getUnits()),
                    assignment.getStart(),
                    assignment.getFinish(),
                    assignment.getActualStart(),
                    assignment.getActualFinish(),
                    assignment.getBaselineStart(),
                    assignment.getBaselineFinish(),
                    DurationData.from(assignment.getWork()),
                    DurationData.from(assignment.getActualWork()),
                    DurationData.from(assignment.getRemainingWork()),
                    DurationData.from(assignment.getBaselineWork()),
                    DurationData.from(assignment.getRegularWork()),
                    DurationData.from(assignment.getOvertimeWork()),
                    assignment.getWorkContour() != null ? emptyToNull(assignment.getWorkContour().getName()) : null
            ));
        }

        if (skippedUnassigned > 0) {
            warnings.add("Da bo qua " + skippedUnassigned
                    + " ban ghi phan bo noi bo chua gan nguon luc (unassigned placeholder) cua Microsoft Project.");
        }

        return assignments;
    }

    static boolean isUnassignedSentinelResource(Resource resource) {
        return Integer.valueOf(0).equals(resource.getUniqueID())
                && emptyToNull(resource.getName()) == null;
    }

    static boolean isUnassignedPlaceholder(ResourceAssignment assignment) {
        Resource resource = assignment.getResource();
        if (resource == null && assignment.getResourceUniqueID() == null) {
            return true;
        }
        return resource != null && isUnassignedSentinelResource(resource);
    }

    private static String mapRelationCode(RelationType type) {
        if (type == null) {
            return null;
        }
        return switch (type) {
            case FINISH_START -> "FS";
            case START_START -> "SS";
            case FINISH_FINISH -> "FF";
            case START_FINISH -> "SF";
        };
    }

    private static Double toDouble(Number number) {
        return number != null ? number.doubleValue() : null;
    }

    private static String emptyToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value;
    }
}
