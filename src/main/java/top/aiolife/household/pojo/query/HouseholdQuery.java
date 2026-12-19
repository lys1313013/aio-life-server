package top.aiolife.household.pojo.query;

import lombok.Data;

@Data
public class HouseholdQuery {
    private String keyword;
    private Long typeId;
    private Integer status;
}
