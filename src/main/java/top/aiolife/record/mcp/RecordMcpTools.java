package top.aiolife.record.mcp;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.bean.BeanUtil;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.util.CollectionUtils;
import top.aiolife.core.id.IdCodec;
import top.aiolife.mcp.annotation.McpTool;
import top.aiolife.mcp.annotation.McpToolProvider;
import top.aiolife.record.convertor.RecordApiConvertor;
import top.aiolife.record.mcp.req.TimeRecordDateRangeMcpReq;
import top.aiolife.record.mcp.req.TimeRecordSaveMcpReq;
import top.aiolife.record.mcp.req.TimeRecordUpdateMcpReq;
import top.aiolife.record.mcp.vo.TimeTrackerCategoryMcpVO;
import top.aiolife.record.pojo.req.ThoughtSaveReq;
import top.aiolife.record.pojo.req.TimeRecordReq;
import top.aiolife.record.pojo.vo.TimeRecordDateRangeVO;
import top.aiolife.record.service.ITimeRecordService;
import top.aiolife.record.service.ITimeTrackerCategoryService;
import top.aiolife.record.service.ThoughtCreationService;
import top.aiolife.sso.service.SecondaryLockGuard;

@McpToolProvider
@RequiredArgsConstructor
public class RecordMcpTools {

    private final ThoughtCreationService thoughtCreationService;
    private final ITimeRecordService timeRecordService;
    private final ITimeTrackerCategoryService timeTrackerCategoryService;
    private final SecondaryLockGuard secondaryLockGuard;

    @McpTool("查询指定日期范围内的所有时间记录，包含时迹描述（备注），以及仅有运动名称和运动次数的运动明细")
    public List<TimeRecordDateRangeVO> time_record_queryByDateRange(TimeRecordDateRangeMcpReq req) {
        long userId = StpUtil.getLoginIdAsLong();
        var records = timeRecordService.queryByDateRangeForAI(userId, req.getStartDate(), req.getEndDate());
        if (records.stream().anyMatch(record -> !CollectionUtils.isEmpty(record.getExercises()))) {
            secondaryLockGuard.checkMenus(userId, "/record/exercise");
        }
        return records;
    }

    @McpTool("新增时迹；省略起止分钟时追加今天末条记录之后至当前时刻。补记历史日期或指定时段须同时提供 startMinute/endMinute（0–1439，闭区间）")
    public String time_record_save(TimeRecordSaveMcpReq req) {
        TimeRecordReq actualReq = new TimeRecordReq();
        BeanUtil.copyProperties(req, actualReq);

        long userId = StpUtil.getLoginIdAsLong();
        LocalDate date = req.getDate() != null ? req.getDate() : LocalDate.now();

        if ((req.getStartMinute() == null) != (req.getEndMinute() == null)) {
            throw new IllegalArgumentException("startMinute 与 endMinute 必须同时提供");
        }
        if (req.getStartMinute() == null && !date.equals(LocalDate.now())) {
            throw new IllegalArgumentException("非今天的记录必须提供 startMinute/endMinute");
        }
        // 显式时间直接保存，省略时按今天的最后一段追加。
        int startMinute;
        int endMinute;
        if (req.getStartMinute() != null) {
            startMinute = req.getStartMinute();
            endMinute = req.getEndMinute();
        } else {
            // 开始时间自动从数据库中查询，最后一条 + 1
            Integer lastEndMinute = timeRecordService.findLatestEndMinute(userId, date);
            startMinute = lastEndMinute != null ? lastEndMinute + 1 : 0;

            // 结束时间为当前时间
            LocalTime now = LocalTime.now();
            endMinute = now.getHour() * 60 + now.getMinute();
        }
        if (startMinute < 0 || endMinute > 1439 || startMinute > endMinute) {
            throw new IllegalArgumentException("时间范围无效或今天已无可追加时段；起止须在 0–1439 且结束不早于开始");
        }

        actualReq.setStartMinute(startMinute);
        actualReq.setEndMinute(endMinute);
        if (actualReq.getDate() == null) {
            actualReq.setDate(date);
        }

        timeRecordService.saveTimeRecord(userId, actualReq);

        // 格式化时间并返回给大模型
        String startTimeStr = String.format("%02d:%02d", startMinute / 60, startMinute % 60);
        String endTimeStr = String.format("%02d:%02d", endMinute / 60, endMinute % 60);
        return String.format("保存成功！开始时间：%s，结束时间：%s，持续时长：%d分钟", startTimeStr, endTimeStr, endMinute - startMinute + 1);
    }

    @McpTool("修改当前用户已有时迹。id 必填，至少提供一个修改字段。省略保留，不接受 null，标题和描述用空字符串清空。已有运动明细随日期迁移，阅读／观影关联保持原值")
    public boolean time_record_update(TimeRecordUpdateMcpReq req) {
        if (req.getCategoryId() == null
                && req.getDate() == null
                && req.getStartMinute() == null
                && req.getEndMinute() == null
                && req.getTitle() == null
                && req.getDescription() == null) {
            throw new IllegalArgumentException("至少提供一个要修改的时迹字段");
        }
        if (req.getCategoryId() != null) {
            // 转换器会忽略无法解析的分类 ID，先拒绝超出 long 范围的值。
            IdCodec.decode(req.getCategoryId());
        }

        TimeRecordReq update = new TimeRecordReq();
        BeanUtil.copyProperties(req, update);
        timeRecordService.updateTimeRecordFields(StpUtil.getLoginIdAsLong(), update);
        return true;
    }

    @McpTool("保存一条闪念，可填写备注")
    public boolean thought_save(ThoughtSaveReq req) {
        thoughtCreationService.create(StpUtil.getLoginIdAsLong(), req);
        return true;
    }

    @McpTool("查询用户的所有时迹分类（含合并的公共分类）")
    public List<TimeTrackerCategoryMcpVO> time_tracker_category_list() {
        var items = RecordApiConvertor.INSTANCE.toTimeTrackerCategoryVOList(
                timeTrackerCategoryService.listUserVisibleCategories(StpUtil.getLoginIdAsLong()));
        if (items == null) {
            return List.of();
        }
        return items.stream()
                .map(c -> new TimeTrackerCategoryMcpVO(
                        c.getId(),
                        items.stream()
                                .filter(parent -> parent.getId().equals(c.getParentId()))
                                .map(parent -> parent.getName() + " / " + c.getName())
                                .findFirst()
                                .orElse(c.getName())))
                .toList();
    }
}
