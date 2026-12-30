package top.aiolife.record.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.capture.service.DoubanSourceGuard;
import top.aiolife.record.mapper.ReadRecordMapper;
import top.aiolife.record.pojo.entity.ReadRecordEntity;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;
import top.aiolife.record.pojo.req.DoubanBookImportItemReq;
import top.aiolife.record.pojo.req.DoubanBookImportReq;
import top.aiolife.record.pojo.vo.DoubanImportPreviewVO;
import top.aiolife.record.pojo.vo.DoubanImportResultVO;
import top.aiolife.record.util.DoubanSubjectUrl;

@Service
@RequiredArgsConstructor
public class DoubanBookImportService {
    private static final int MAX_RECORDS = 10_000;
    private final ReadRecordMapper reads;
    private final IUserThirdPartyAccountService accounts;
    private final DoubanSourceGuard sources;

    public DoubanImportPreviewVO preview(long userId, DoubanBookImportReq request) {
        var result = new DoubanImportPreviewVO();
        var rows = validate(userId, request, result);
        if (rows.isEmpty()) {
            return result;
        }
        var keys = rows.stream().map(row -> row.subject().subjectId()).toList();
        var existing = reads
                .selectList(new LambdaQueryWrapper<ReadRecordEntity>()
                        .select(ReadRecordEntity::getId, ReadRecordEntity::getTitle, ReadRecordEntity::getExternalKey)
                        .eq(ReadRecordEntity::getUserId, userId)
                        .eq(ReadRecordEntity::getPlatform, "douban")
                        .in(ReadRecordEntity::getExternalKey, keys))
                .stream()
                .collect(Collectors.groupingBy(ReadRecordEntity::getExternalKey));
        for (var row : rows) {
            var key = row.subject().subjectId();
            var matches = existing.getOrDefault(key, List.of());
            if (matches.isEmpty()) {
                result.setNewCount(result.getNewCount() + 1);
            } else if (matches.size() == 1) {
                var match = matches.getFirst();
                result.setDuplicateCount(result.getDuplicateCount() + 1);
                result.getDuplicates()
                        .add(new DoubanImportPreviewVO.DuplicateItem(
                                row.number(),
                                key,
                                row.item().getTitle(),
                                match.getId().toString(),
                                match.getTitle()));
            } else {
                result.addError(row.number(), "书架中有多条相同的豆瓣条目，请先处理重复记录");
            }
        }
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public DoubanImportResultVO importRecords(long userId, DoubanBookImportReq request) {
        var validation = new DoubanImportPreviewVO();
        var rows = validate(userId, request, validation);
        if (!validation.getErrors().isEmpty()) {
            var first = validation.getErrors().getFirst();
            throw new IllegalArgumentException(
                    (first.getRowNumber() > 0 ? "第 " + first.getRowNumber() + " 行：" : "") + first.getMessage());
        }
        var subjectIds = rows.stream().map(row -> row.subject().subjectId()).toList();
        var existing = sources.lockBooks(userId, subjectIds);
        int created = 0, updated = 0, skipped = 0;
        for (var row : rows) {
            String subjectId = row.subject().subjectId();
            var book = existing.get(subjectId);
            if (book != null && !"overwrite".equals(request.getDuplicatePolicy())) {
                skipped++;
                continue;
            }
            if (book == null) {
                book = new ReadRecordEntity();
                book.setUserId(userId);
                book.fillCreateCommonField(userId);
                apply(book, row);
                reads.insert(book);
                created++;
            } else {
                book.fillUpdateCommonField(userId);
                apply(book, row);
                reads.updateById(book);
                updated++;
            }
        }
        return new DoubanImportResultVO(created, updated, skipped);
    }

    private List<BookRow> validate(long userId, DoubanBookImportReq request, DoubanImportPreviewVO result) {
        DoubanImportValidation.validateMetadata(request, "douban-book-export", userId, accounts, result);
        var records = request.getRecords();
        result.setTotal(records == null ? 0 : records.size());
        if (result.getTotal() == 0) {
            result.addError(0, "Books 工作表中没有可导入记录");
        }
        if (result.getTotal() > MAX_RECORDS) {
            result.addError(0, "单次最多导入 " + MAX_RECORDS + " 条记录");
        }
        String policy = request.getDuplicatePolicy();
        if (policy != null && !"skip".equals(policy) && !"overwrite".equals(policy)) {
            result.addError(0, "重复记录处理方式仅支持 skip 或 overwrite");
        }
        if (!result.getErrors().isEmpty()) {
            return List.of();
        }

        var rows = new ArrayList<BookRow>();
        var seen = new HashSet<String>();
        for (int i = 0; i < records.size(); i++) {
            var item = records.get(i);
            int number = item == null || item.getRowNumber() == null ? i + 2 : item.getRowNumber();
            try {
                if (item == null) {
                    throw new IllegalArgumentException("记录不能为空");
                }
                var subject = DoubanSubjectUrl.parse(item.getUrl());
                if (subject.mediaType() != DoubanSubjectUrl.MediaType.BOOK
                        || !subject.subjectId().equals(item.getDoubanSubjectId())
                        || subject.subjectId().length() > 255) {
                    throw new IllegalArgumentException("url 必须与 douban_subject_id 指向同一豆瓣图书");
                }
                if (item.getTitle() == null || item.getTitle().isBlank()) {
                    throw new IllegalArgumentException("title 不能为空");
                }
                checkLength(item.getTitle(), 255, "title");
                checkLength(item.getRemark(), 1000, "remark");
                if (item.getStatus() == null || item.getStatus() == ProgressStatusEnum.ON_HOLD) {
                    throw new IllegalArgumentException("status 仅支持想读、在读和读过");
                }
                if (item.getRating() != null && (item.getRating() < 1 || item.getRating() > 5)) {
                    throw new IllegalArgumentException("rating 必须为 1-5 的整数");
                }
                if (!seen.add(subject.subjectId())) {
                    throw new IllegalArgumentException("文件内存在重复的 douban_subject_id");
                }
                rows.add(new BookRow(number, item, subject));
            } catch (IllegalArgumentException ex) {
                result.addError(number, ex.getMessage());
            }
        }
        return rows;
    }

    private static void checkLength(String text, int max, String field) {
        if (text != null && text.codePointCount(0, text.length()) > max) {
            throw new IllegalArgumentException(field + " 不能超过 " + max + " 个字符");
        }
    }

    private static void apply(ReadRecordEntity book, BookRow row) {
        var item = row.item();
        book.setTitle(item.getTitle());
        book.setType(1);
        book.setUrl(row.subject().canonicalUrl());
        book.setStatus(item.getStatus());
        if (item.getAuthor() != null && !item.getAuthor().isBlank()) {
            book.setAuthor(item.getAuthor());
        }
        if (item.getPublication() != null && !item.getPublication().isBlank()) {
            book.setPublication(item.getPublication());
        }
        if (item.getRemark() != null && !item.getRemark().isBlank()) {
            book.setRemark(item.getRemark());
        }
        if (item.getRating() != null) {
            book.setRating(item.getRating());
        }
        var date = item.getMarkedDate();
        if (date == null) {
            return;
        }
        book.setMarkedDate(date);
        if (item.getStatus() == ProgressStatusEnum.COMPLETED
                && book.getFinishDate() == null
                && (book.getStartDate() == null || !date.isBefore(book.getStartDate()))) {
            book.setFinishDate(date);
        }
        if (item.getStatus() == ProgressStatusEnum.IN_PROGRESS
                && book.getStartDate() == null
                && (book.getFinishDate() == null || !date.isAfter(book.getFinishDate()))) {
            book.setStartDate(date);
        }
    }

    private record BookRow(int number, DoubanBookImportItemReq item, DoubanSubjectUrl.Subject subject) {}
}
