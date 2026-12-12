package top.aiolife.record.api;

import java.util.List;
import org.junit.jupiter.api.Test;
import top.aiolife.record.pojo.entity.ThoughtEntity;
import top.aiolife.record.service.IThoughtService;
import top.aiolife.record.service.ThoughtCreationService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ThoughtDashboardTest {
    @Test
    void testDashboard_隐藏正文不进入首页摘要() {
        var service = mock(IThoughtService.class);
        var controller = new ThoughtController(service, mock(ThoughtCreationService.class));
        var hidden = new ThoughtEntity();
        hidden.setId(9007199254740993L);
        hidden.setContent("隐藏正文");
        hidden.setHiddenContent(true);
        var visible = new ThoughtEntity();
        visible.setId(9007199254740994L);
        visible.setContent("可见正文");
        when(service.listPinnedForUser(7L)).thenReturn(List.of(hidden, visible));

        var items = controller.dashboardThoughts("7").getData();

        assertEquals(hidden.getId(), items.getFirst().getId());
        assertTrue(items.getFirst().getHiddenContent());
        assertNull(items.getFirst().getContent());
        assertEquals("可见正文", items.getLast().getContent());
        assertEquals("隐藏正文", hidden.getContent());
    }
}
