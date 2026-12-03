package com.huangbuild.mpp.model;

import java.time.LocalDate;

/**
 * Daily timephased breakdown sliced by MPXJ's TimescaleHelper for assignments
 * that contain timephased data.
 */
public record TimephasedDailyData(
        LocalDate date,
        Double workHours,
        Double plannedWorkHours,
        Double actualWorkHours,
        Double remainingWorkHours,
        Double baselineWorkHours,
        Double cost,
        Double actualCost,
        Double baselineCost,
        Double materialUnits,
        Double actualMaterialUnits,
        Double remainingMaterialUnits
) {
}
