package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.aiolife.core.web.UpdateFields;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;

/** BVideoProgressReq：仅包含接口允许写入的字段。 */
@Data
@EqualsAndHashCode(callSuper = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class BVideoProgressReq extends UpdateFields {

    @JsonSetter(nulls = Nulls.FAIL)
    private String title;

    /**
     * B站视频URL
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private String url;

    /**
     * 视频封面URL
     */
    private String cover;

    /**
     * 视频时长（单位秒）
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer durationSeconds;

    /**
     * 已观看时长（秒）
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer watchedDurationSeconds;

    private Integer episodes;

    private Integer currentEpisode;

    @JsonSetter(nulls = Nulls.FAIL)
    private ProgressStatusEnum status;

    /**
     * 学习笔记
     */
    private String notes;

    /**
     * BV号
     */
    @NotBlank
    private String bvid;

    /**
     * AV号
     */
    private String aid;

    /**
     * 视频描述
     */
    private String description;

    /**
     * UP主信息（JSON格式存储）
     */
    private String ownerName;

    /**
     * 分集信息（JSON格式存储）
     */
    private String pagesInfo;

    public void setCover(String cover) {
        this.cover = provided("cover", cover);
    }

    public void setCurrentEpisode(Integer currentEpisode) {
        this.currentEpisode = provided("currentEpisode", currentEpisode);
    }
}
