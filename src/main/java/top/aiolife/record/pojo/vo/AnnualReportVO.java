package top.aiolife.record.pojo.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDate;
import java.util.List;

/** 按业务日期去重。无记录的章节为空，不返回正文、内部 ID 或关联账号。 */
public record AnnualReportVO(
        int year,
        int currentYear,
        @JsonFormat(pattern = "yyyy-MM-dd") LocalDate through,
        int activeDays,
        List<Integer> monthlyDays,
        Moment first,
        int streakDays,
        @JsonFormat(pattern = "yyyy-MM-dd") LocalDate streakStart,
        Moment moment,
        Time time,
        Exercise exercise,
        Works books,
        Works movies,
        int thoughts,
        int memos,
        int tasks,
        int goals,
        int events,
        int milestones,
        Items devices,
        Items clothes,
        int outfits,
        Items household,
        int memberships,
        Footprints footprints,
        int statusDays,
        int honors,
        String lockedMenuPath,
        Integer expiresInMillis) {

    /** 首日及同日来源最多的一天。后者并列取最早一天，只有一种来源时省略。 */
    public record Moment(@JsonFormat(pattern = "yyyy-MM-dd") LocalDate date, List<String> sources) {}

    public record Time(int days, int minutes, List<Category> categories) {}

    public record Category(String name, int minutes) {}

    public record Exercise(int days, String favorite, int favoriteDays) {}

    /** 同一外部作品年内只计一次。只带回第一部完成作品的标题。 */
    public record Works(
            int count, @JsonFormat(pattern = "yyyy-MM-dd") LocalDate firstDate, String firstTitle) {}

    /** 物品只展示第一件的日期、名称，不带回金额、配置、订单或照片。 */
    public record Items(
            int count, @JsonFormat(pattern = "yyyy-MM-dd") LocalDate firstDate, String firstName) {}

    public record Footprints(int count, int cities) {}
}
