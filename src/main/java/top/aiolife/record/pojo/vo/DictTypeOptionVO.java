package top.aiolife.record.pojo.vo;

import lombok.AllArgsConstructor;
import lombok.Data;

/** 通用分类可用层级。 */
@Data
@AllArgsConstructor
public class DictTypeOptionVO {
    private String value;
    private String label;
    private int maxLevel;
}
