package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.aiolife.core.web.UpdateFields;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;

/** BVideoUpdateReq：仅包含接口允许写入的字段。 */
@Data
@EqualsAndHashCode(callSuper = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class BVideoUpdateReq extends UpdateFields {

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

    public void setEpisodes(Integer episodes) {
        this.episodes = provided("episodes", episodes);
    }

    public void setCurrentEpisode(Integer currentEpisode) {
        this.currentEpisode = provided("currentEpisode", currentEpisode);
    }

    public void setNotes(String notes) {
        this.notes = provided("notes", notes);
    }

    public void setBvid(String bvid) {
        this.bvid = provided("bvid", bvid);
    }

    public void setAid(String aid) {
        this.aid = provided("aid", aid);
    }

    public void setDescription(String description) {
        this.description = provided("description", description);
    }

    public void setOwnerName(String ownerName) {
        this.ownerName = provided("ownerName", ownerName);
    }

    public void setPagesInfo(String pagesInfo) {
        this.pagesInfo = provided("pagesInfo", pagesInfo);
    }
}
