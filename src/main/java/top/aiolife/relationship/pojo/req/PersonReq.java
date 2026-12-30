package top.aiolife.relationship.pojo.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import top.aiolife.core.web.UpdateFields;

/**
 * 人物创建/更新请求
 */
@Getter
@EqualsAndHashCode(callSuper = true)
@Setter
@NoArgsConstructor
public class PersonReq extends UpdateFields {

    @JsonSetter(nulls = Nulls.FAIL)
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

    @Valid
    @JsonSetter(nulls = Nulls.FAIL)
    private List<@NotNull(message = "公司经历不能为空") PersonCompanyReq> companies = List.of();

    private String socialLinks;
    private String notes;

    public void setCompanies(List<PersonCompanyReq> companies) {
        this.companies = provided("companies", companies);
    }

    public void setAvatar(String value) {
        this.avatar = provided("avatar", value);
    }

    public void setCategory(String value) {
        this.category = provided("category", value);
    }

    public void setDescription(String value) {
        this.description = provided("description", value);
    }

    public void setTags(String value) {
        this.tags = provided("tags", value);
    }

    public void setBirthday(String value) {
        this.birthday = provided("birthday", value);
    }

    public void setPhone(String value) {
        this.phone = provided("phone", value);
    }

    public void setEmail(String value) {
        this.email = provided("email", value);
    }

    public void setPrimarySchool(String value) {
        this.primarySchool = provided("primarySchool", value);
    }

    public void setJuniorHighSchool(String value) {
        this.juniorHighSchool = provided("juniorHighSchool", value);
    }

    public void setHighSchool(String value) {
        this.highSchool = provided("highSchool", value);
    }

    public void setUndergraduateSchool(String value) {
        this.undergraduateSchool = provided("undergraduateSchool", value);
    }

    public void setMastersSchool(String value) {
        this.mastersSchool = provided("mastersSchool", value);
    }

    public void setDoctoralSchool(String value) {
        this.doctoralSchool = provided("doctoralSchool", value);
    }

    public void setUndergraduateSchoolId(String value) {
        this.undergraduateSchoolId = provided("undergraduateSchoolId", value);
    }

    public void setMastersSchoolId(String value) {
        this.mastersSchoolId = provided("mastersSchoolId", value);
    }

    public void setDoctoralSchoolId(String value) {
        this.doctoralSchoolId = provided("doctoralSchoolId", value);
    }

    public void setSocialLinks(String value) {
        this.socialLinks = provided("socialLinks", value);
    }

    public void setNotes(String value) {
        this.notes = provided("notes", value);
    }
}
