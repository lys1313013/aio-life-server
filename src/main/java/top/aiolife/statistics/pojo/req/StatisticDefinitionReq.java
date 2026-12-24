package top.aiolife.statistics.pojo.req;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 管理端保存完整草稿，关系和字段仅使用目录标识。 */
public record StatisticDefinitionReq(
        @NotBlank @Pattern(regexp = "[a-z][a-z0-9_]{1,47}") String code,
        @NotBlank @Size(max = 50) String name,
        @NotBlank @Size(max = 48) String source,
        @NotBlank @Size(max = 48) String dateField,
        @NotNull @Size(max = 8) List<@NotBlank String> relations,
        @NotEmpty @Size(max = 32) List<@Valid @NotNull StatisticFieldReq> fields,
        @NotNull @Size(max = 12) List<@Valid @NotNull StatisticFilterReq> filters) {}
