package top.aiolife.record.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** 目标和成就共用的数值进度。先按原始值判定，再计算展示百分比。 */
public record ProgressMeasure(BigDecimal current, BigDecimal target, boolean strict) {
    public static ProgressMeasure atLeast(int current, int target) {
        return new ProgressMeasure(BigDecimal.valueOf(current), BigDecimal.valueOf(target), false);
    }

    public boolean achieved() {
        int comparison = current.compareTo(target);
        return strict ? comparison > 0 : comparison >= 0;
    }

    public int percent() {
        if (achieved()) {
            return 100;
        }
        if (target.signum() == 0) {
            return 0;
        }
        return current.movePointRight(2)
                .divide(target, 0, RoundingMode.HALF_UP)
                .max(BigDecimal.ZERO)
                .min(BigDecimal.valueOf(99))
                .intValueExact();
    }
}
