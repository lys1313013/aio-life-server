package top.aiolife.record.pojo.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 周报快照。不可见的业务整段省略，分钟和秒分别按原业务精度统计。 */
public record WeeklyAnalysisVO(String period, String previousPeriod, Time time, Exercise exercise, Reading reading) {
    @Schema(name = "WeeklyMetric")
    public record Metric(String label, String value, String change, String comparison, String insight) {}

    @Schema(name = "WeeklyTime")
    public record Time(
            Metric metric, int minutes, int previousMinutes, String previousValue, List<Category> categories) {}

    @Schema(name = "WeeklyCategory")
    public record Category(
            String name,
            int minutes,
            int previousMinutes,
            String value,
            String previousValue,
            String share,
            String change) {}

    @Schema(name = "WeeklyExercise")
    public record Exercise(Metric metric, List<Workout> workouts) {}

    @Schema(name = "WeeklyWorkout")
    public record Workout(int weekday, String date, String types) {}

    @Schema(name = "WeeklyReading")
    public record Reading(Metric metric, List<ReadingDay> days) {}

    @Schema(name = "WeeklyReadingDay")
    public record ReadingDay(String weekday, int seconds, String value) {}
}
