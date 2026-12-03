package com.huangbuild.mpp.model;

/**
 * Section C: Task dependency relationship (FS, SS, FF, SF) with lag.
 */
public record RelationData(
        Integer uniqueId,
        Integer predecessorTaskUniqueId,
        Integer predecessorTaskId,
        String predecessorTaskName,
        Integer successorTaskUniqueId,
        Integer successorTaskId,
        String successorTaskName,
        String type,
        String typeName,
        DurationData lag,
        boolean driving
) {
}
