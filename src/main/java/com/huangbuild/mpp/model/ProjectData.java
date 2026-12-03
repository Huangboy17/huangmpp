package com.huangbuild.mpp.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Section A: Project-level metadata, schedule boundaries, status date, and calendars.
 */
public record ProjectData(
        String name,
        String projectTitle,
        LocalDateTime startDate,
        LocalDateTime finishDate,
        LocalDateTime statusDate,
        LocalDateTime currentDate,
        LocalDateTime creationDate,
        LocalDateTime lastSaved,
        String scheduleFrom,
        String author,
        String company,
        String manager,
        String fileType,
        String fileApplication,
        Integer minutesPerDay,
        Integer minutesPerWeek,
        Integer daysPerMonth,
        CalendarData defaultCalendar,
        List<CalendarData> calendars
) {
}
