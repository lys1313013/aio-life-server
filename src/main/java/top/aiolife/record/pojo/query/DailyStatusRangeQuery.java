package top.aiolife.record.pojo.query;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class DailyStatusRangeQuery {
    @NotNull
    private LocalDate startDate;

    @NotNull
    private LocalDate endDate;
}
