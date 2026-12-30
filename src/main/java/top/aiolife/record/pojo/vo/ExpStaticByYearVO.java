package top.aiolife.record.pojo.vo;

import java.util.List;
import lombok.Data;

/**
 * 类功能描述
 *
 * @author Lys
 * @date 2025/10/06 00:28
 */
@Data
public class ExpStaticByYearVO {
    private Integer year;
    private Integer month;
    private List<ExpStaByYearVO> detail;
}
