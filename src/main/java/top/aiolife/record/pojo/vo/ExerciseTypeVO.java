package top.aiolife.record.pojo.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Data;

/** 运动分组与运动项目。保留停用项目供历史回显，写入只选启用分组下的启用项目。 */
@Data
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ExerciseTypeVO {
    private Long id;
    /** 一级分组无此属性，二级项目关联一级分组。 */
    private Long parentId;

    private String dictLabel;
    private String icon;
    private String color;
    /** 0 表示本项或上级已停用，1 表示可用。 */
    private Integer isEnabled;
    /** 可包含 aliases 搜索词和 measureInMinutes 分钟计量开关的 JSON 字符串。 */
    private String extraData;
    /** 按该用户最近运动日期倒序，从 1 开始。 */
    private Integer recentRank;
    /** 按该用户运动天数倒序，至少两个不同运动日才参与。 */
    private Integer frequentRank;
}
