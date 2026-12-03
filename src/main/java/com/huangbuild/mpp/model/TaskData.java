package com.huangbuild.mpp.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Section B: Task and WBS hierarchy data.
 */
public record TaskData(
        Integer id,
        Integer uniqueId,
        String wbs,
        Integer outlineLevel,
        String outlineNumber,
        String name,
        LocalDateTime start,
        LocalDateTime finish,
        DurationData duration,
        LocalDateTime actualStart,
        LocalDateTime actualFinish,
        Double percentComplete,
        Double physicalPercentComplete,
        LocalDateTime baselineStart,
        LocalDateTime baselineFinish,
        DurationData baselineDuration,
        boolean summary,
        boolean milestone,
        Integer parentTaskUniqueId,
        Integer parentTaskId,
        List<Integer> childTaskUniqueIds,
        List<Integer> childTaskIds,
        DurationData work,
        DurationData actualWork,
        DurationData remainingWork,
        DurationData baselineWork,
        String calendarName,
        boolean critical,
        boolean active,
        String notes
) {
}
