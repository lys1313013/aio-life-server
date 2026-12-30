package top.aiolife.record.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.core.resq.PageResp;
import top.aiolife.record.convertor.DailyStatusConvertor;
import top.aiolife.record.mapper.DailyStatusOptionMapper;
import top.aiolife.record.mapper.DailyStatusRecordMapper;
import top.aiolife.record.pojo.entity.DailyStatusOptionEntity;
import top.aiolife.record.pojo.entity.DailyStatusRecordEntity;
import top.aiolife.record.pojo.query.DailyStatusOptionQuery;
import top.aiolife.record.pojo.req.DailyStatusBatchReq;
import top.aiolife.record.pojo.req.DailyStatusCreateReq;
import top.aiolife.record.pojo.req.DailyStatusUpdateReq;
import top.aiolife.record.pojo.vo.DailyStatusBatchVO;
import top.aiolife.record.pojo.vo.DailyStatusOptionVO;
import top.aiolife.record.pojo.vo.DailyStatusRecordVO;

@Service
@RequiredArgsConstructor
public class DailyStatusService {
    private static final DailyStatusConvertor CONVERTOR = DailyStatusConvertor.INSTANCE;
    private static final Pattern EDGES = Pattern.compile("^[\\s\\p{Z}\\uFEFF]+|[\\s\\p{Z}\\uFEFF]+$");
    private static final Set<String> STICKERS = Set.of(
            "home",
            "rest",
            "leave",
            "sick",
            "doctor",
            "shop",
            "clean",
            "laundry",
            "haircut",
            "move",
            "early",
            "late",
            "work",
            "overtime",
            "meeting",
            "remote",
            "shift",
            "interview",
            "read",
            "class",
            "exam",
            "training",
            "write",
            "code",
            "flight",
            "travel",
            "commute",
            "bus",
            "drive",
            "train",
            "hotel",
            "ship",
            "ride",
            "explore",
            "camp",
            "vacation",
            "meal",
            "cook",
            "coffee",
            "breakfast",
            "noodles",
            "salad",
            "burger",
            "pizza",
            "dessert",
            "drink",
            "beer",
            "fruit",
            "run",
            "stroll",
            "walk",
            "cycling",
            "gym",
            "swim",
            "yoga",
            "sport",
            "football",
            "badminton",
            "tabletennis",
            "match",
            "music",
            "cinema",
            "photo",
            "gaming",
            "book",
            "art",
            "sing",
            "guitar",
            "exhibit",
            "park",
            "concert",
            "birthday");

    private final DailyStatusRecordMapper records;
    private final DailyStatusOptionMapper options;

    public List<DailyStatusRecordVO> list(long userId, LocalDate start, LocalDate end) {
        validateRange(start, end);
        return records
                .selectList(new LambdaQueryWrapper<DailyStatusRecordEntity>()
                        .eq(DailyStatusRecordEntity::getUserId, userId)
                        .between(DailyStatusRecordEntity::getStatusDate, start, end)
                        .orderByAsc(DailyStatusRecordEntity::getStatusDate))
                .stream()
                .map(CONVERTOR::toVO)
                .toList();
    }

    public PageResp<DailyStatusOptionVO> options(long userId, DailyStatusOptionQuery query) {
        query.validatePagination();
        var page = options.selectPage(
                new Page<>(query.getPage(), query.getPageSize()),
                new LambdaQueryWrapper<DailyStatusOptionEntity>()
                        .eq(DailyStatusOptionEntity::getUserId, userId)
                        .orderByDesc(DailyStatusOptionEntity::getLastUsedTime, DailyStatusOptionEntity::getId));
        return PageResp.of(page.getRecords(), page.getTotal()).map(CONVERTOR::toVO);
    }

    @Transactional(rollbackFor = Exception.class)
    public DailyStatusRecordVO create(long userId, DailyStatusCreateReq request) {
        var date = request.getStatusDate();
        validateRange(date, date);
        var row = prepare(userId, date, text(request.getStatusText()), sticker(request.getStickerKey()));
        if (records.fillBlankDates(List.of(row)) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "这一天已有记录，请刷新后修改");
        }
        remember(row);
        return CONVERTOR.toVO(row);
    }

    @Transactional(rollbackFor = Exception.class)
    public DailyStatusBatchVO batch(long userId, DailyStatusBatchReq request) {
        var start = request.getStartDate();
        var end = request.getEndDate();
        validateRange(start, end);
        String text = text(request.getStatusText());
        String sticker = sticker(request.getStickerKey());
        var rows = start.datesUntil(end.plusDays(1))
                .map(day -> prepare(userId, day, text, sticker))
                .toList();
        int inserted = records.fillBlankDates(rows);
        if (inserted > 0) {
            remember(rows.getFirst());
        }
        return new DailyStatusBatchVO(inserted, rows.size() - inserted, list(userId, start, end));
    }

    @Transactional(rollbackFor = Exception.class)
    public DailyStatusRecordVO update(long userId, long id, DailyStatusUpdateReq request) {
        var update = owned(userId, id);
        boolean hasText = request.hasField("statusText");
        boolean hasSticker = request.hasField("stickerKey");
        if (!hasText && !hasSticker) {
            throw invalid("请提交要修改的状态或贴纸");
        }
        if (hasText) {
            update.set(DailyStatusRecordEntity::getStatusText, text(request.getStatusText()));
        }
        if (hasSticker) {
            update.set(DailyStatusRecordEntity::getStickerKey, sticker(request.getStickerKey()));
        }
        requireUpdated(records.update(null, update));
        var row = records.selectOne(new LambdaQueryWrapper<DailyStatusRecordEntity>()
                .eq(DailyStatusRecordEntity::getId, id)
                .eq(DailyStatusRecordEntity::getUserId, userId));
        remember(row);
        return CONVERTOR.toVO(row);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(long userId, long id) {
        requireUpdated(records.update(null, owned(userId, id).set(DailyStatusRecordEntity::getIsDeleted, 1)));
    }

    private static LambdaUpdateWrapper<DailyStatusRecordEntity> owned(long userId, long id) {
        return new LambdaUpdateWrapper<DailyStatusRecordEntity>()
                .eq(DailyStatusRecordEntity::getUserId, userId)
                .eq(DailyStatusRecordEntity::getId, id)
                .set(DailyStatusRecordEntity::getUpdateUser, userId)
                .set(DailyStatusRecordEntity::getUpdateTime, LocalDateTime.now());
    }

    private static void requireUpdated(int count) {
        if (count != 1) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "记录不存在");
        }
    }

    private void remember(DailyStatusRecordEntity row) {
        options.remember(IdWorker.getId(), row.getUserId(), row.getStatusText(), row.getStickerKey());
    }

    private static DailyStatusRecordEntity prepare(long userId, LocalDate date, String text, String sticker) {
        var row = new DailyStatusRecordEntity();
        row.setId(IdWorker.getId());
        row.setUserId(userId);
        row.setStatusDate(date);
        row.setStatusText(text);
        row.setStickerKey(sticker);
        row.fillCreateCommonField(userId);
        return row;
    }

    private static void validateRange(LocalDate start, LocalDate end) {
        if (start == null || end == null || start.getYear() < 1000 || end.getYear() > 9999 || end.isBefore(start)) {
            throw invalid("请填写有效的起止日期");
        }
        if (ChronoUnit.DAYS.between(start, end) >= 366) {
            throw invalid("一次最多选择 366 天");
        }
    }

    private static String text(String value) {
        String text = value == null ? "" : EDGES.matcher(value).replaceAll("");
        if (text.isEmpty() || text.length() > 100) {
            throw invalid("状态文字应为 1 到 100 个字符");
        }
        return text;
    }

    private static String sticker(String value) {
        if (value != null && !STICKERS.contains(value)) {
            throw invalid("请选择有效的贴纸");
        }
        return value;
    }

    private static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
