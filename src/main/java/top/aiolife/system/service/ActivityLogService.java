package top.aiolife.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.io.IOException;
import java.io.Writer;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import top.aiolife.core.mybatis.IlikeQuery;
import top.aiolife.core.mybatis.QueryLimit;
import top.aiolife.core.resq.PageResp;
import top.aiolife.system.mapper.ActivityLogMapper;
import top.aiolife.system.pojo.entity.ActivityLogEntity;
import top.aiolife.system.pojo.query.ActivityLogQuery;

@Service
@RequiredArgsConstructor
public class ActivityLogService {
    private final ActivityLogMapper mapper;

    public PageResp<ActivityLogEntity> list(String type, ActivityLogQuery query) {
        String normalized = normalize(type);
        query.validateRange();
        if ("OPERATION".equals(normalized)) {
            var operationPage = mapper.selectOperationPage(new Page<>(query.getPage(), query.getPageSize()), query);
            return PageResp.of(operationPage.getRecords(), operationPage.getTotal());
        }
        var page = mapper.selectPage(
                new Page<>(query.getPage(), query.getPageSize()),
                filter(normalized, query).orderByDesc(ActivityLogEntity::getCreateTime, ActivityLogEntity::getId));
        return PageResp.of(page.getRecords(), page.getTotal());
    }

    /** 按游标分批导出当前筛选的全部数据，避免把全表载入内存。 */
    public void export(String type, ActivityLogQuery query, Writer writer) throws IOException {
        String normalized = normalize(type);
        query.validateRange();
        if ("OPERATION".equals(normalized)) {
            exportOperations(query, writer);
            return;
        }
        var wrapper = filter(normalized, query);
        // 以导出开始时的最大 ID 为界，排除导出过程中新增的记录。
        var newest = mapper.selectList(QueryLimit.rows(wrapper.orderByDesc(ActivityLogEntity::getId), 1));
        writer.write('\ufeff');
        writer.write("序号,用户账号,用户名称,IP地址,浏览器," + ("ACCESS".equals(type) ? "登录方式," : "功能名称,功能项,") + "结果,操作时间\r\n");
        if (newest.isEmpty()) {
            return;
        }
        Long cursor = null;
        long index = 0;
        while (true) {
            var batchFilter = filter(type, query)
                    .le(ActivityLogEntity::getId, newest.getFirst().getId())
                    .lt(cursor != null, ActivityLogEntity::getId, cursor)
                    .orderByDesc(ActivityLogEntity::getId);
            List<ActivityLogEntity> batch = mapper.selectList(QueryLimit.rows(batchFilter, 1000));
            if (batch.isEmpty()) {
                break;
            }
            for (var row : batch) {
                writer.write(++index + "," + csv(row.getUsername()) + "," + csv(row.getNickname()) + ","
                        + csv(row.getClientIp()) + "," + csv(row.getBrowser()) + ","
                        + ("ACCESS".equals(type)
                                ? csv(row.getAccessType())
                                : csv(row.getFunctionName()) + "," + csv(row.getFunctionItem()))
                        + ","
                        + (Boolean.TRUE.equals(row.getSuccess()) ? "成功" : "失败") + ","
                        + csv(row.getCreateTime().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))) + "\r\n");
            }
            cursor = batch.getLast().getId();
        }
    }

    public ActivityLogEntity detail(Long id) {
        if (id == null || id <= 0) {
            throw new IllegalArgumentException("日志ID无效");
        }
        var row = mapper.selectOne(new LambdaQueryWrapper<ActivityLogEntity>()
                .eq(ActivityLogEntity::getId, id)
                .eq(ActivityLogEntity::getLogType, "OPERATION"));
        if (row == null) {
            throw new IllegalArgumentException("操作日志不存在");
        }
        return row;
    }

    private void exportOperations(ActivityLogQuery query, Writer writer) throws IOException {
        Long maxId = mapper.operationMaxId(query);
        writer.write('\ufeff');
        writer.write("序号,用户ID,用户名,功能点,请求地址,请求方式,请求参数,请求时间,处理时间(ms),请求IP,服务器IP,结果\r\n");
        if (maxId == null) {
            return;
        }
        Long cursor = null;
        long index = 0;
        while (true) {
            var batch = mapper.exportOperations(query, maxId, cursor);
            if (batch.isEmpty()) {
                break;
            }
            for (var row : batch) {
                String time = row.getRequestTime() == null
                        ? "未采集"
                        : row.getRequestTime().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS"));
                writer.write(++index + "," + csv(row.getUserId() == null ? "" : "'" + row.getUserId()) + ","
                        + csv(row.getUsername()) + "," + csv(functionPoint(row)) + "," + csv(row.getRequestPath()) + ","
                        + csv(row.getRequestMethod() == null ? "未采集" : row.getRequestMethod()) + ","
                        + csv(
                                row.getRequestParams() == null
                                        ? "未采集"
                                        : "{}".equals(row.getRequestParams().replaceAll("\\s", ""))
                                                ? "无参数"
                                                : row.getRequestParams())
                        + ","
                        + csv(time) + ","
                        + csv(
                                row.getDurationMs() == null
                                        ? "未采集"
                                        : row.getDurationMs().toString()) + ","
                        + csv(row.getClientIp()) + "," + csv(row.getServerIp() == null ? "未采集" : row.getServerIp())
                        + ","
                        + (Boolean.TRUE.equals(row.getSuccess()) ? "成功" : "失败") + "\r\n");
            }
            cursor = batch.getLast().getId();
        }
    }

    private static String functionPoint(ActivityLogEntity row) {
        return (row.getFunctionName() == null ? "接口操作" : row.getFunctionName())
                + (row.getFunctionItem() == null ? "" : " · " + row.getFunctionItem());
    }

    private static String normalize(String type) {
        return type == null ? null : type.toUpperCase(Locale.ROOT);
    }

    private LambdaQueryWrapper<ActivityLogEntity> filter(String type, ActivityLogQuery query) {
        if (!List.of("OPERATION", "ACCESS").contains(type)) {
            throw new IllegalArgumentException("日志类型无效");
        }
        query.validateRange();
        var wrapper = new LambdaQueryWrapper<ActivityLogEntity>().eq(ActivityLogEntity::getLogType, type);
        if (StringUtils.hasText(query.getUsername())) {
            // 将通配符视为账号字面值。
            String account = query.getUsername()
                    .trim()
                    .replace("\\", "\\\\")
                    .replace("%", "\\%")
                    .replace("_", "\\_");
            IlikeQuery.anyOf(wrapper, account, ActivityLogEntity::getUsername);
        }
        if (query.getStartDate() != null) {
            wrapper.ge(ActivityLogEntity::getCreateTime, query.getStartDate().atStartOfDay());
        }
        if (query.getEndDate() != null) {
            wrapper.lt(
                    ActivityLogEntity::getCreateTime,
                    query.getEndDate().plusDays(1).atStartOfDay());
        }
        return wrapper;
    }

    static String csv(String value) {
        if (value == null) {
            return "\"\"";
        }
        // 账号等字段可能来自用户输入，阻止电子表格将其作为公式执行。
        String trimmed = value.stripLeading();
        if (!trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0)) >= 0
                || value.startsWith("\t")
                || value.startsWith("\r")
                || value.startsWith("\n")) {
            value = "'" + value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
