package com.huangbuild.mpp.model;

import java.util.List;

/**
 * Section E: Timephased data for a single ResourceAssignment.
 */
public record TimephasedAssignmentData(
        Integer assignmentUniqueId,
        Integer taskUniqueId,
        Integer taskId,
        String taskName,
        Integer resourceUniqueId,
        Integer resourceId,
        String resourceName,
        String resourceType,
        String resourceGroup,
        String materialLabel,
        List<TimephasedSegmentData> rawSegments,
        List<TimephasedDailyData> dailyDistribution
) {
}
