package com.huangbuild.mpp.model;

/**
 * Section D (part 1): Resource metadata and aggregate work metrics.
 */
public record ResourceData(
        Integer id,
        Integer uniqueId,
        String name,
        String type,
        String group,
        String code,
        String materialLabel,
        Double maxUnits,
        String calendarName,
        DurationData work,
        DurationData actualWork,
        DurationData remainingWork,
        DurationData baselineWork
) {
}
