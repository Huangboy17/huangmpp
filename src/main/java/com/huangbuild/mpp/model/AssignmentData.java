package com.huangbuild.mpp.model;

import java.time.LocalDateTime;

/**
 * Section D (part 2): Resource Assignment mapping tasks to resources with units and work metrics.
 */
public record AssignmentData(
        Integer uniqueId,
        Integer taskUniqueId,
        Integer taskId,
        String taskName,
        Integer resourceUniqueId,
        Integer resourceId,
        String resourceName,
        String resourceType,
        Double units,
        LocalDateTime start,
        LocalDateTime finish,
        LocalDateTime actualStart,
        LocalDateTime actualFinish,
        LocalDateTime baselineStart,
        LocalDateTime baselineFinish,
        DurationData work,
        DurationData actualWork,
        DurationData remainingWork,
        DurationData baselineWork,
        DurationData regularWork,
        DurationData overtimeWork,
        String workContour
) {
}
