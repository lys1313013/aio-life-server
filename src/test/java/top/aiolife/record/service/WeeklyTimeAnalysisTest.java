package top.aiolife.record.service;

import java.util.List;
import org.junit.jupiter.api.Test;
import top.aiolife.record.service.WeeklyTimeAnalysis.Usage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeeklyTimeAnalysisTest {
    @Test
    void 两期总时长相等时仍能看出时间去向与最大的增减() {
        var report = WeeklyTimeAnalysis.analyze(
                List.of(new Usage("阅读", 0, 120), new Usage("运动", 120, 0), new Usage("休息", 360, 360)));
        assertEquals("时迹 · 休息", report.metric().label());
        assertEquals("6小时", report.metric().value());
        assertEquals("75%", report.categories().getFirst().share());
        assertTrue(report.metric().insight().contains("运动增加最多（2小时）"));
        assertTrue(report.metric().insight().contains("阅读减少最多（2小时）"));
        assertEquals("↓ 2小时", report.categories().getLast().change());
        assertEquals(report, WeeklyTimeAnalysis.fromSnapshot(report));
    }

    @Test
    void 任一周空白不误报增加或减少() {
        for (var usage : List.of(new Usage("工作", 90, 0), new Usage("工作", 0, 90))) {
            var report = WeeklyTimeAnalysis.analyze(List.of(usage));
            assertEquals("—", report.categories().getFirst().change());
            assertTrue(report.metric().insight().contains("暂不比较"));
        }
        assertEquals("暂无记录", WeeklyTimeAnalysis.analyze(List.of()).metric().value());
    }

    @Test
    void 分类持平且极小占比不被舍入成零() {
        var report = WeeklyTimeAnalysis.analyze(List.of(new Usage("工作", 2000, 2000), new Usage("运动", 1, 1)));
        assertEquals("<0.1%", report.categories().getLast().share());
        assertTrue(report.metric().insight().contains("各分类用时与上一周持平"));
    }
}
