package top.aiolife.record.pojo.query;

import java.util.Set;
import lombok.Getter;
import lombok.Setter;

/**
 * 类功能描述
 *
 * @author Lys
 * @date 2025/04/06 17:41
 */
@Getter
@Setter
public class SysDictTypeQuery {

    private String dictType;

    private String dictLabel;
    private String sortField;
    private boolean descending;

    public void setSortField(String sortField) {
        if (sortField != null
                && !Set.of(
                                "dictLabel",
                                "dictValue",
                                "dictType",
                                "dictName",
                                "sortOrder",
                                "isEnabled",
                                "remark",
                                "updateTime")
                        .contains(sortField)) {
            throw new IllegalArgumentException("不支持的字典排序字段");
        }
        this.sortField = sortField;
    }
}
