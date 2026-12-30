package top.aiolife.record.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import top.aiolife.record.convertor.RecordApiConvertor;
import top.aiolife.record.mapper.ITimeRecordMapper;
import top.aiolife.record.pojo.entity.TimeRecordEntity;
import top.aiolife.record.pojo.vo.TimeRecordListVO;

/** 日列表和时段推荐通过同一 Spring 代理读取单日记录，事务内直接查库。 */
@Service
@RequiredArgsConstructor
public class TimeRecordDayCache {
    public static final String CACHE_NAME = "timeRecordDay:v1";
    private final ITimeRecordMapper timeRecordMapper;

    @Cacheable(
            cacheNames = CACHE_NAME,
            cacheManager = "cacheManager",
            key = "#userId + ':' + #date",
            condition =
                    "!T(org.springframework.transaction.support.TransactionSynchronizationManager).isActualTransactionActive()")
    public List<TimeRecordListVO> queryDay(long userId, LocalDate date) {
        Objects.requireNonNull(date, "date");
        List<TimeRecordEntity> records = timeRecordMapper.selectList(new LambdaQueryWrapper<TimeRecordEntity>()
                .select(
                        TimeRecordEntity::getId, TimeRecordEntity::getDate,
                        TimeRecordEntity::getCategoryId, TimeRecordEntity::getStartMinute,
                        TimeRecordEntity::getEndMinute, TimeRecordEntity::getTitle,
                        TimeRecordEntity::getRelateId, TimeRecordEntity::getRelateType)
                .eq(TimeRecordEntity::getUserId, userId)
                .eq(TimeRecordEntity::getDate, date)
                .orderByDesc(TimeRecordEntity::getUpdateTime, TimeRecordEntity::getId));
        return RecordApiConvertor.INSTANCE.toTimeRecordListVOList(records);
    }
}
