package top.aiolife.household.pojo.req;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

/** 多件同款按单价录入，独立跟踪每件的使用周期。 */
@Getter
@Setter
public class HouseholdCreateReq extends HouseholdItemReq {
    @NotNull
    @Min(1)
    @Max(100)
    private Integer quantity = 1;
}
