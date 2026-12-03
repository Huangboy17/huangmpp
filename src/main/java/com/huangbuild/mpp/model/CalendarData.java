package com.huangbuild.mpp.model;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

/**
 * Normalized representation of a Microsoft Project calendar.
 */
public record CalendarData(
        Integer uniqueId,
        String name,
        String type,
        boolean isDefault,
        boolean derived,
        Integer parentCalendarUniqueId,
        Integer minutesPerDay,
        Integer minutesPerWeek,
        Integer daysPerMonth,
        List<String> workingDays,
        Map<String, List<WorkingHoursRange>> hoursByDay,
        List<CalendarExceptionData> exceptions
) {
    public record WorkingHoursRange(
            LocalTime start,
            LocalTime end
    ) {
    }

    public record CalendarExceptionData(
            String name,
            LocalDate fromDate,
            LocalDate toDate,
            boolean working
    ) {
    }
}
