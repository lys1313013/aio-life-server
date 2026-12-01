package top.aiolife.relationship.pojo.vo;

import java.util.List;
import lombok.Data;

/** 高校及当前用户记录的关联人物。 */
@Data
public class UniversityDetailVO {
    private String id;
    private String name;
    private List<UniversityPersonVO> people;
}
