package com.huangbuild.mpp.model;

import org.mpxj.Duration;

/**
 * Normalized representation of an MPXJ Duration value.
 */
public record DurationData(
        Double value,
        String unit,
        String display
) {
    public static DurationData from(Duration duration) {
        if (duration == null) {
            return null;
        }
        String unitName = duration.getUnits() != null ? duration.getUnits().getName() : null;
        return new DurationData(duration.getDuration(), unitName, duration.toString());
    }
}
