package top.aiolife.statistics.pojo.req;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** 发布、下架仅作用于管理员看到的修订。 */
public record StatisticRevisionReq(
        @NotNull @Min(1) Integer revision) {}
