package top.aiolife.statistics.pojo.req;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 按包含首尾的日期查询。groupBy 为 day 时可指定每日达标下限，返回达标日数。 */
public record StatisticQueryReq(
        @Valid @NotNull StatisticMeasureReq measure,
        @NotNull LocalDate start,
        @NotNull LocalDate end,
        @Pattern(regexp = "day|total") String groupBy,
        @Positive @Digits(integer = 12, fraction = 2) BigDecimal dailyMinimum) {}
