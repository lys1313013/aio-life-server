package top.aiolife.relationship.pojo.vo;

import java.util.List;
import lombok.Data;

/** 接口专用字段。 */
@Data
public class PersonDetailVO {
    private String id;
    private String name;
    private String avatar;
    private String category;
    private String description;
    private String tags;
    private String birthday;
    private String phone;
    private String email;
    private String primarySchool;
    private String juniorHighSchool;
    private String highSchool;
    private String undergraduateSchool;
    private String mastersSchool;
    private String doctoralSchool;
    private String undergraduateSchoolId;
    private String mastersSchoolId;
    private String doctoralSchoolId;
    private List<PersonCompanyVO> companies;
    private String socialLinks;
    private String notes;
    private List<RelationshipDetailVO> relationships;
}
