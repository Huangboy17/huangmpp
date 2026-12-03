package com.huangbuild.mpp.model;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Top-level normalized JSON output schema for HuangMPPParser.
 */
public record ParseResult(
        ParserMetadata metadata,
        ProjectData project,
        List<TaskData> tasks,
        List<RelationData> relations,
        List<ResourceData> resources,
        List<AssignmentData> assignments,
        List<TimephasedAssignmentData> timephasedData,
        List<String> warnings,
        List<String> errors
) {
    public record ParserMetadata(
            String parserName,
            String parserVersion,
            String mpxjVersion,
            String sourceFile,
            OffsetDateTime parsedAt
    ) {
    }
}
