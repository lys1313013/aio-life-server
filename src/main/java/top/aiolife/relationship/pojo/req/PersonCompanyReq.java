package top.aiolife.relationship.pojo.req;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/** 人物的一段公司经历。 */
public record PersonCompanyReq(
        @NotBlank(message = "请输入公司名称") String name,

        @Pattern(regexp = "[0-9]{4}-[0-9]{2}-[0-9]{2}", message = "开始日期格式应为 yyyy-MM-dd")
        String startDate,

        @Pattern(regexp = "[0-9]{4}-[0-9]{2}-[0-9]{2}", message = "结束日期格式应为 yyyy-MM-dd")
        String endDate,

        @NotNull(message = "请选择是否至今") Boolean ongoing) {

    @AssertTrue(message = "至今的公司经历不能填写结束日期")
    @JsonIgnore
    public boolean isOngoingPeriodValid() {
        return !Boolean.TRUE.equals(ongoing) || endDate == null;
    }

    @AssertTrue(message = "公司日期无效或结束日期早于开始日期")
    @JsonIgnore
    public boolean isPeriodValid() {
        try {
            LocalDate start = startDate == null ? null : LocalDate.parse(startDate);
            LocalDate end = endDate == null ? null : LocalDate.parse(endDate);
            return start == null || end == null || !end.isBefore(start);
        } catch (DateTimeParseException e) {
            return false;
        }
    }
}
