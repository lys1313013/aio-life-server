package top.aiolife.relationship.pojo.vo;

import java.util.List;
import lombok.Data;

/** 高校关联人物和该人物在校就读的学段。 */
@Data
public class UniversityPersonVO {
    private String id;
    private String name;
    private List<String> stages;
}
