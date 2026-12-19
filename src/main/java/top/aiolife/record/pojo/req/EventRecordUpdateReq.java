package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.aiolife.core.id.AttachmentKey;
import top.aiolife.core.web.UpdateFields;

/** EventRecordUpdateReq：仅包含接口允许写入的字段。 */
@Data
@EqualsAndHashCode(callSuper = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class EventRecordUpdateReq extends UpdateFields {

    @NotNull
    private Long id;

    @JsonSetter(nulls = Nulls.FAIL)
    private String title;

    /**
     * 演出者、主讲人或嘉宾
     */
    private String participants;

    /**
     * 活动类型(演唱会/音乐节/技术分享等)
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private String eventType;

    /**
     * 活动日期
     */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @JsonSetter(nulls = Nulls.FAIL)
    private LocalDate eventDate;

    /**
     * 活动城市
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private String city;

    /**
     * 活动地点
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private String venue;

    /**
     * 票价或报名费
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private BigDecimal ticketPrice;

    /**
     * 座位信息
     */
    private String seatInfo;

    /**
     * 活动时长(分钟)
     */
    private Integer durationMinutes;

    /**
     * 活动评分(1-5)
     */
    private Integer rating;

    /**
     * 活动评价
     */
    private String review;

    /**
     * 购票或报名平台
     */
    private String purchasePlatform;

    /**
     * 购票或报名订单号
     */
    private String orderNumber;

    /**
     * 关联文件ID列表（提交时用于绑定）
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private List<@Pattern(regexp = AttachmentKey.PATTERN) String> fileIds;

    public void setParticipants(String participants) {
        this.participants = provided("participants", participants);
    }

    public void setSeatInfo(String seatInfo) {
        this.seatInfo = provided("seatInfo", seatInfo);
    }

    public void setDurationMinutes(Integer durationMinutes) {
        this.durationMinutes = provided("durationMinutes", durationMinutes);
    }

    public void setRating(Integer rating) {
        this.rating = provided("rating", rating);
    }

    public void setReview(String review) {
        this.review = provided("review", review);
    }

    public void setPurchasePlatform(String purchasePlatform) {
        this.purchasePlatform = provided("purchasePlatform", purchasePlatform);
    }

    public void setOrderNumber(String orderNumber) {
        this.orderNumber = provided("orderNumber", orderNumber);
    }
}
