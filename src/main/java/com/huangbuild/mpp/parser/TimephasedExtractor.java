package com.huangbuild.mpp.parser;

import com.huangbuild.mpp.model.DurationData;
import com.huangbuild.mpp.model.TimephasedAssignmentData;
import com.huangbuild.mpp.model.TimephasedDailyData;
import com.huangbuild.mpp.model.TimephasedSegmentData;
import org.mpxj.Duration;
import org.mpxj.LocalDateTimeRange;
import org.mpxj.ProjectFile;
import org.mpxj.Resource;
import org.mpxj.ResourceAssignment;
import org.mpxj.ResourceType;
import org.mpxj.Task;
import org.mpxj.TimeUnit;
import org.mpxj.TimephasedCost;
import org.mpxj.TimephasedWork;
import org.mpxj.TimescaleUnits;
import org.mpxj.common.TimescaleHelper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Extracts Timephased Assignment data strictly when present in the project file.
 * Never fabricates timephased records for assignments that have no timephased data.
 */
public final class TimephasedExtractor {

    private static final long MAX_DAILY_EXPANSION_DAYS = 3650L;
    private static final double EPSILON = 1e-9;

    public List<TimephasedAssignmentData> extract(ProjectFile projectFile, List<String> warnings) {
        List<TimephasedAssignmentData> results = new ArrayList<>();
        if (projectFile == null || projectFile.getResourceAssignments() == null) {
            return results;
        }

        int assignmentsWithoutTimephased = 0;
        for (ResourceAssignment assignment : projectFile.getResourceAssignments()) {
            if (assignment == null || ProjectDataExtractor.isUnassignedPlaceholder(assignment)) {
                continue;
            }

            try {
                List<TimephasedSegmentData> rawSegments = collectRawSegments(assignment);
                if (rawSegments.isEmpty()) {
                    assignmentsWithoutTimephased++;
                    continue;
                }

                List<TimephasedDailyData> dailyDistribution = extractDailyDistribution(
                        assignment, rawSegments, warnings);

                Task task = assignment.getTask();
                Resource resource = assignment.getResource();

                results.add(new TimephasedAssignmentData(
                        assignment.getUniqueID(),
                        assignment.getTaskUniqueID(),
                        task != null ? task.getID() : null,
                        task != null ? emptyToNull(task.getName()) : null,
                        assignment.getResourceUniqueID(),
                        resource != null ? resource.getID() : null,
                        resource != null ? emptyToNull(resource.getName()) : null,
                        resource != null && resource.getType() != null ? resource.getType().name() : null,
                        resource != null ? emptyToNull(resource.getGroup()) : null,
                        resource != null ? emptyToNull(resource.getMaterialLabel()) : null,
                        rawSegments,
                        dailyDistribution
                ));
            } catch (Exception ex) {
                warnings.add("Khong the trich xuat du lieu timephased cho assignment uniqueId="
                        + assignment.getUniqueID() + ": " + ex.getMessage());
            }
        }

        if (assignmentsWithoutTimephased > 0 && results.isEmpty()) {
            warnings.add("File khong chua du lieu Timephased Assignment chi tiet cho "
                    + assignmentsWithoutTimephased + " phan bo nguon luc.");
        }

        return results;
    }

    private List<TimephasedSegmentData> collectRawSegments(ResourceAssignment assignment) {
        List<TimephasedSegmentData> segments = new ArrayList<>();

        appendWorkSegments(segments, "PLANNED_WORK", assignment.getRawTimephasedPlannedWork());
        appendWorkSegments(segments, "ACTUAL_REGULAR_WORK", assignment.getRawTimephasedActualRegularWork());
        appendWorkSegments(segments, "REMAINING_REGULAR_WORK", assignment.getRawTimephasedRemainingRegularWork());
        appendWorkSegments(segments, "ACTUAL_OVERTIME_WORK", assignment.getRawTimephasedActualOvertimeWork());
        appendWorkSegments(segments, "REMAINING_OVERTIME_WORK", assignment.getRawTimephasedRemainingOvertimeWork());
        appendWorkSegments(segments, "BASELINE_WORK", assignment.getRawTimephasedBaselineWork(0));
        appendWorkSegments(segments, "BUDGET_WORK", assignment.getRawTimephasedBudgetWork());

        appendCostSegments(segments, "ACTUAL_COST", assignment.getRawTimephasedActualCost());
        appendCostSegments(segments, "BASELINE_COST", assignment.getRawTimephasedBaselineCost(0));
        appendCostSegments(segments, "BUDGET_COST", assignment.getRawTimephasedBudgetCost());

        return segments;
    }

    private void appendWorkSegments(
            List<TimephasedSegmentData> target,
            String category,
            List<TimephasedWork> source
    ) {
        if (source == null || source.isEmpty()) {
            return;
        }
        for (TimephasedWork item : source) {
            if (item == null) {
                continue;
            }
            target.add(new TimephasedSegmentData(
                    category,
                    item.getStart(),
                    item.getFinish(),
                    DurationData.from(item.getTotalAmount()),
                    DurationData.from(item.getAmountPerHour()),
                    null,
                    null
            ));
        }
    }

    private void appendCostSegments(
            List<TimephasedSegmentData> target,
            String category,
            List<TimephasedCost> source
    ) {
        if (source == null || source.isEmpty()) {
            return;
        }
        for (TimephasedCost item : source) {
            if (item == null) {
                continue;
            }
            target.add(new TimephasedSegmentData(
                    category,
                    item.getStart(),
                    item.getFinish(),
                    null,
                    null,
                    toDouble(item.getTotalAmount()),
                    toDouble(item.getAmountPerHour())
            ));
        }
    }

    private List<TimephasedDailyData> extractDailyDistribution(
            ResourceAssignment assignment,
            List<TimephasedSegmentData> rawSegments,
            List<String> warnings
    ) {
        List<TimephasedDailyData> dailyList = new ArrayList<>();

        LocalDateTime minStart = null;
        LocalDateTime maxFinish = null;
        for (TimephasedSegmentData seg : rawSegments) {
            if (seg.start() != null && (minStart == null || seg.start().isBefore(minStart))) {
                minStart = seg.start();
            }
            if (seg.finish() != null && (maxFinish == null || seg.finish().isAfter(maxFinish))) {
                maxFinish = seg.finish();
            }
        }

        if (minStart == null || maxFinish == null || maxFinish.isBefore(minStart)) {
            return dailyList;
        }

        LocalDate startDate = minStart.toLocalDate();
        LocalDate endDateInclusive = maxFinish.toLocalDate();
        long daySpan = ChronoUnit.DAYS.between(startDate, endDateInclusive) + 1;
        if (daySpan <= 0 || daySpan > MAX_DAILY_EXPANSION_DAYS) {
            warnings.add("Bo qua phan bo theo ngay (dailyDistribution) cho assignment uniqueId="
                    + assignment.getUniqueID() + " do khoang thoi gian vuot gioi han (" + daySpan + " ngay).");
            return dailyList;
        }

        TimescaleHelper timescaleHelper = new TimescaleHelper();
        List<LocalDateTimeRange> ranges = timescaleHelper.createTimescale(
                startDate.atStartOfDay(),
                (int) daySpan,
                TimescaleUnits.DAYS
        );

        if (ranges == null || ranges.isEmpty()) {
            return dailyList;
        }

        List<Duration> work = safeDurationList(() -> assignment.getTimephasedWork(ranges, TimeUnit.HOURS));
        List<Duration> plannedWork = safeDurationList(() -> assignment.getTimephasedPlannedWork(ranges, TimeUnit.HOURS));
        List<Duration> actualWork = safeDurationList(() -> assignment.getTimephasedActualWork(ranges, TimeUnit.HOURS));
        List<Duration> remainingWork = safeDurationList(() -> assignment.getTimephasedRemainingWork(ranges, TimeUnit.HOURS));
        List<Duration> baselineWork = safeDurationList(() -> assignment.getTimephasedBaselineWork(0, ranges, TimeUnit.HOURS));

        List<Number> cost = safeNumberList(() -> assignment.getTimephasedCost(ranges));
        List<Number> actualCost = safeNumberList(() -> assignment.getTimephasedActualCost(ranges));
        List<Number> baselineCost = safeNumberList(() -> assignment.getTimephasedBaselineCost(0, ranges));

        Resource resource = assignment.getResource();
        boolean isMaterial = resource != null && resource.getType() == ResourceType.MATERIAL;
        List<Number> material = isMaterial ? safeNumberList(() -> assignment.getTimephasedMaterial(ranges)) : null;
        List<Number> actualMaterial = isMaterial ? safeNumberList(() -> assignment.getTimephasedActualMaterial(ranges)) : null;
        List<Number> remainingMaterial = isMaterial ? safeNumberList(() -> assignment.getTimephasedRemainingMaterial(ranges)) : null;

        for (int i = 0; i < ranges.size(); i++) {
            Double workHours = extractDurationValue(work, i);
            Double plannedWorkHours = extractDurationValue(plannedWork, i);
            Double actualWorkHours = extractDurationValue(actualWork, i);
            Double remainingWorkHours = extractDurationValue(remainingWork, i);
            Double baselineWorkHours = extractDurationValue(baselineWork, i);

            Double costVal = extractNumberValue(cost, i);
            Double actualCostVal = extractNumberValue(actualCost, i);
            Double baselineCostVal = extractNumberValue(baselineCost, i);

            Double materialVal = extractNumberValue(material, i);
            Double actualMaterialVal = extractNumberValue(actualMaterial, i);
            Double remainingMaterialVal = extractNumberValue(remainingMaterial, i);

            if (hasAnyNonZero(
                    workHours, plannedWorkHours, actualWorkHours, remainingWorkHours, baselineWorkHours,
                    costVal, actualCostVal, baselineCostVal,
                    materialVal, actualMaterialVal, remainingMaterialVal
            )) {
                dailyList.add(new TimephasedDailyData(
                        ranges.get(i).getStart().toLocalDate(),
                        workHours,
                        plannedWorkHours,
                        actualWorkHours,
                        remainingWorkHours,
                        baselineWorkHours,
                        costVal,
                        actualCostVal,
                        baselineCostVal,
                        materialVal,
                        actualMaterialVal,
                        remainingMaterialVal
                ));
            }
        }

        return dailyList;
    }

    private interface ListSupplier<T> {
        List<T> get();
    }

    private List<Duration> safeDurationList(ListSupplier<Duration> supplier) {
        try {
            return supplier.get();
        } catch (Exception ignored) {
            return null;
        }
    }

    private List<Number> safeNumberList(ListSupplier<Number> supplier) {
        try {
            return supplier.get();
        } catch (Exception ignored) {
            return null;
        }
    }

    private static Double extractDurationValue(List<Duration> list, int index) {
        if (list == null || index >= list.size()) {
            return null;
        }
        Duration d = list.get(index);
        return d != null ? d.getDuration() : null;
    }

    private static Double extractNumberValue(List<Number> list, int index) {
        if (list == null || index >= list.size()) {
            return null;
        }
        Number n = list.get(index);
        return n != null ? n.doubleValue() : null;
    }

    private static boolean hasAnyNonZero(Double... values) {
        for (Double v : values) {
            if (v != null && Math.abs(v) > EPSILON) {
                return true;
            }
        }
        return false;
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
