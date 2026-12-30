package top.aiolife.record.pojo.vo;

import java.util.List;
import lombok.Data;

/**
 * 类功能描述
 *
 * @author Lys
 * @date 2025/10/03 01:11
 */
@Data
public class IncStaticByYearVO {
    private Integer year;

    private Integer month;

    private List<IncStaByYearVO> detail;
}
