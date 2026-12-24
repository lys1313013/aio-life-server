package top.aiolife.statistics.pojo.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 管理端选择的字段和开放能力。 */
public record StatisticFieldReq(
        @NotBlank @Size(max = 48) String code,
        @NotBlank @Size(max = 40) String name,
        @NotNull @Size(max = 12) String unit,
        @NotNull Boolean filterable,
        @NotNull @Size(max = 6) List<@NotBlank String> functions) {}
