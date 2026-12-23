package top.aiolife.record.pojo.vo;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ExpenseTagChangeVO {
    private Long id;
    private List<ExpenseTagVO> tags;
}
