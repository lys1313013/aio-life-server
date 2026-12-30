package top.aiolife.record.pojo.req;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import top.aiolife.statistics.pojo.req.StatisticMeasureReq;

/** 手动记录时省略 measure，自动统计绑定已发布视图。 */
public record GoalConditionReq(
        @Valid StatisticMeasureReq measure,

        @NotNull @Positive @Digits(integer = 12, fraction = 2)
        BigDecimal value) {}
