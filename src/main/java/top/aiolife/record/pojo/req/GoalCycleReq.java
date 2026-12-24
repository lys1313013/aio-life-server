package top.aiolife.record.pojo.req;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

/** 周期规则，按 type 确定间隔单位。dates 中 1–7 表示星期，月内日期 32 表示月末。 */
public record GoalCycleReq(
        @NotNull @Min(1) @Max(365) Integer interval,
        @NotBlank @Size(max = 16) String scope,
        @NotNull @Size(max = 32) List<@NotNull Integer> dates,
        @NotNull @Size(max = 366) List<@NotNull LocalDate> excluded,
        @NotBlank @Pattern(regexp = "total|days|rate") String mode,
        @NotNull @Min(1) @Max(10) Integer required,
        @NotEmpty @Size(max = 10) List<@Valid @NotNull GoalConditionReq> conditions) {}
