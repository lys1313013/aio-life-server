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
public class MovieReq extends UpdateFields {
    @NotNull
    private Long id;

    @JsonSetter(nulls = Nulls.FAIL)
    private String title;

    @JsonIgnore
    private Long retryCoverWorkId;

    @JsonSetter(nulls = Nulls.FAIL)
    private Integer type;

    @JsonIgnore
    private String castNamesJson;

    private String director;
    private String url;

    @Schema(description = "更新时省略保留自定义封面，传 null 移除，传上传后的文件 ID 替换")
    @Pattern(regexp = AttachmentKey.PATTERN)
    private String fileId;

    private String coverImgUrl;

    @JsonSetter(nulls = Nulls.FAIL)
    private ProgressStatusEnum status;

    @JsonSetter(nulls = Nulls.FAIL)
    private Integer totalProgress;

    @JsonSetter(nulls = Nulls.FAIL)
    private Integer currentProgress;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @Schema(description = "开始观看日期，切换到在看时若无原日期且未传则补当天，传 null 清空")
    private LocalDate startDate;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @Schema(description = "看完日期，切换到看完时若无原日期且未传则补当天，传 null 清空")
    private LocalDate finishDate;

    private Integer rating;

    @JsonIgnore
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private boolean ratingProvided;

    @JsonSetter("rating")
    public void setRating(Integer rating) {
        this.rating = rating;
        this.ratingProvided = true;
    }

    @JsonIgnore
    public boolean isRatingProvided() {
        return ratingProvided;
    }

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

    public void setDirector(String director) {
        this.director = provided("director", director);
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
