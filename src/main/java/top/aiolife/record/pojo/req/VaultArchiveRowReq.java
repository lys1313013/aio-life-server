package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class VaultArchiveRowReq {
    @NotBlank
    private String id;
    @NotNull
    private String title;
    private String website;
    private String category;
    private String username;
    @NotBlank
    private String password;
    @NotBlank
    private String salt;
    private String remark;
    private Boolean favorite;
    @NotNull
    private Integer isDeleted;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @NotNull
    private LocalDateTime createTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @NotNull
    private LocalDateTime updateTime;
}
