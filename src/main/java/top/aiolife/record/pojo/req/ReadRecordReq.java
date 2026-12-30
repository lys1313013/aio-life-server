package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.id.AttachmentKey;
import top.aiolife.core.web.UpdateFields;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;

@Data
@EqualsAndHashCode(callSuper = true)
public class ReadRecordReq extends UpdateFields {
    @Schema(description = "阅读记录 ID，从新增响应或阅读查询获得")
    @NotNull
    private Long id;

    @Schema(description = "书名或文章标题")
    @JsonSetter(nulls = Nulls.FAIL)
    private String title;

    @JsonIgnore
    private Long retryCoverWorkId;

    @Schema(
            description = "阅读类型：1=书籍，2=文章或网页",
            allowableValues = {"1", "2"})
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer type;

    @Schema(description = "作者")
    private String author;

    @Schema(description = "原文或豆瓣书籍条目地址；同一用户的相同豆瓣条目只保存一次")
    private String url;

    @Schema(description = "更新时省略保留自定义封面，传 null 移除，传上传后的文件 ID 替换")
    @Pattern(regexp = AttachmentKey.PATTERN)
    private String fileId;

    @Schema(description = "待导入的封面图片 URL；服务端上传为文件后保存 fileId")
    private String coverImgUrl;

    @Schema(description = "阅读状态：not_started=想读，in_progress=在读，completed=读完，on_hold=搁置")
    @JsonSetter(nulls = Nulls.FAIL)
    private ProgressStatusEnum status;

    @Schema(description = "总页数或总进度；与 currentProgress 使用同一单位，百分比口径时填 100")
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer totalProgress;

    @Schema(description = "当前页数或进度；与 totalProgress 使用同一单位")
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer currentProgress;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @Schema(description = "开始阅读日期；切换到在读时若无原日期且未传则补当天，传 null 清空")
    private LocalDate startDate;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @Schema(description = "读完日期；切换到读完时若无原日期且未传则补当天，传 null 清空")
    private LocalDate finishDate;

    @Schema(description = "阅读备注")
    private String remark;

    @JsonIgnore
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private boolean fileIdProvided;

    @JsonSetter("fileId")
    public void setFileId(String fileId) {
        this.fileId = fileId;
        this.fileIdProvided = true;
    }

    public boolean hasFileId() {
        return fileIdProvided;
    }

    public void setAuthor(String author) {
        this.author = provided("author", author);
    }

    public void setUrl(String url) {
        this.url = provided("url", url);
    }

    public void setStartDate(LocalDate startDate) {
        this.startDate = provided("startDate", startDate);
    }

    public void setFinishDate(LocalDate finishDate) {
        this.finishDate = provided("finishDate", finishDate);
    }

    public void setRemark(String remark) {
        this.remark = provided("remark", remark);
    }
}
