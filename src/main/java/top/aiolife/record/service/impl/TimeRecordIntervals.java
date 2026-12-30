package top.aiolife.record.service.impl;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import top.aiolife.record.pojo.entity.TimeRecordEntity;

/** 当天分钟闭区间的校验、时长及第一个可用时间段。 */
final class TimeRecordIntervals {
    private TimeRecordIntervals() {}

    /** 分钟采用闭区间；时长只由有效起止时间计算，不能由请求独立写入。 */
    static void calculateDuration(TimeRecordEntity entity) {
        Integer start = entity.getStartMinute();
        Integer end = entity.getEndMinute();
        if (start == null || end == null) {
            throw new IllegalArgumentException("开始时间和结束时间不能为空");
        }
        if (start < 0 || start > 1439 || end < 0 || end > 1439) {
            throw new IllegalArgumentException("开始时间和结束时间必须在 0 到 1439 之间");
        }
        if (end < start) {
            throw new IllegalArgumentException("结束时间不能早于开始时间");
        }
        entity.setDurationMinutes(end - start + 1);
    }

    static TimeRecordEntity recommend(List<TimeRecordEntity> input, LocalDate targetDate, LocalDateTime now) {
        var records = new ArrayList<>(input);
        records.sort(Comparator.comparingInt(TimeRecordEntity::getStartMinute));

        boolean isToday = now.toLocalDate().equals(targetDate);
        int lastEndTime = -1;
        int startTime = 0;
        int endTime = 0;
        boolean foundGap = false;

        for (TimeRecordEntity record : records) {
            if (record.getStartMinute() > lastEndTime + 1) {
                startTime = lastEndTime + 1;
                endTime = record.getStartMinute() - 1;
                foundGap = true;
                break;
            }
            lastEndTime = Math.max(lastEndTime, record.getEndMinute());
        }

        if (!foundGap) {
            startTime = lastEndTime + 1;
            if (startTime > 1439) {
                return null;
            }
            if (isToday) {
                endTime = now.getHour() * 60 + now.getMinute();
            } else {
                endTime = startTime + 29;
            }
        }

        if (endTime < startTime) {
            endTime = startTime;
        }

        // 限制最大值为 1439 (23:59)
        if (endTime > 1439) {
            endTime = 1439;
        }

        TimeRecordEntity result = new TimeRecordEntity();
        result.setStartMinute(startTime);
        result.setEndMinute(endTime);
        result.setDate(targetDate);
        result.setDurationMinutes(endTime - startTime + 1);

        return result;
    }
}
