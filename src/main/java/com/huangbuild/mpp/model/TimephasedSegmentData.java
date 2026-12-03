package com.huangbuild.mpp.model;

import java.time.LocalDateTime;

/**
 * Raw timephased work or cost segment extracted directly from MPXJ without fabrication.
 */
public record TimephasedSegmentData(
        String category,
        LocalDateTime start,
        LocalDateTime finish,
        DurationData totalWork,
        DurationData amountPerHour,
        Double totalCost,
        Double costPerHour
) {
}
