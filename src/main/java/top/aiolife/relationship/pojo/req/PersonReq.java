package top.aiolife.relationship.pojo.req;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * 人物创建/更新请求
 */
@Getter
@Setter
@NoArgsConstructor
public class PersonReq {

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
    @NotNull(message = "公司经历须为数组")
    private List<@NotNull(message = "公司经历不能为空") PersonCompanyReq> companies = List.of();
    @JsonIgnore
    private boolean companiesProvided;
    private String socialLinks;
    private String notes;

    public void setCompanies(List<PersonCompanyReq> companies) {
        this.companies = companies;
        this.companiesProvided = true;
    }
}
