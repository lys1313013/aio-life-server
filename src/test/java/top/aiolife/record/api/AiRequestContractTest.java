package top.aiolife.record.api;

import cn.dev33.satoken.stp.StpUtil;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import top.aiolife.record.pojo.req.TimeRecordReq;
import top.aiolife.record.service.IReadRecordService;
import top.aiolife.record.service.ITaskService;
import top.aiolife.record.service.ITimeRecordService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 最小 HTTP 入参必须与公开 Schema 描述相符，不访问业务库。 */
class AiRequestContractTest {
    @Test
    void 新增时迹补今天但拒绝缺少端点更新可仅改标题() throws Exception {
        var service = mock(ITimeRecordService.class);
        when(service.saveTimeRecord(anyLong(), any())).thenAnswer(call -> {
            TimeRecordReq request = call.getArgument(1);
            if (request.getDate() == null) {
                request.setDate(LocalDate.now());
            }
            return "9007199254740993";
        });
        var controller = new TimeRecordController(service);
        var mvc = mvc(controller);
        try (var login = mockStatic(cn.dev33.satoken.stp.StpUtil.class)) {
            login.when(cn.dev33.satoken.stp.StpUtil::getLoginIdAsString).thenReturn("1");
            mvc.perform(post("/timeRecord")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"startMinute\":600,\"endMinute\":659}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data").value("9007199254740993"));
            var captured = ArgumentCaptor.forClass(TimeRecordReq.class);
            verify(service).saveTimeRecord(eq(1L), captured.capture());
            assertEquals(LocalDate.now(), captured.getValue().getDate());
            for (String body : new String[] {"{}", "{\"startMinute\":600}", "{\"startMinute\":0,\"endMinute\":1440}"}) {
                mvc.perform(post("/timeRecord")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                        .andExpect(status().isBadRequest());
            }
            mvc.perform(put("/timeRecord/9007199254740993")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"title\":\"只改标题\"}"))
                    .andExpect(status().isOk());
            verify(service).updateTimeRecord(eq(1L), captured.capture());
            assertEquals("9007199254740993", captured.getValue().getId());
            assertNull(captured.getValue().getStartMinute());
            assertNull(captured.getValue().getEndMinute());
        }
    }

    private org.springframework.test.web.servlet.MockMvc mvc(Object controller) {
        return MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(
                        new top.aiolife.core.web.CurrentUserIdArgumentResolver(),
                        new top.aiolife.core.web.CurrentTokenArgumentResolver())
                .build();
    }

    @Test
    void 阅读最小新增只需标题并返回精确ID() throws Exception {
        var service = mock(IReadRecordService.class);
        when(service.saveRecord(any())).thenReturn(9007199254740993L);
        var mvc = MockMvcBuilders.standaloneSetup(new ReadRecordController(service))
                .build();
        mvc.perform(post("/read-record").contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"模拟书籍\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("9007199254740993"));
        for (String body : new String[] {"{}", "{\"type\":1}", "{\"title\":\"书名\",\"type\":3}"}) {
            mvc.perform(post("/read-record")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest());
        }
        verify(service, times(1)).saveRecord(any());
    }

    @Test
    void 待办优先级拒绝枚举之外的数字() throws Exception {
        var service = mock(ITaskService.class);
        var mvc = mvc(new TaskController(service));
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsString).thenReturn("1");
            String body = """
                    {"title":"待办","priority":3,"status":0,"isStarred":0,"steps":[],"version":0}
                    """;
            mvc.perform(post("/tasks").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
            mvc.perform(put("/tasks/9007199254740993")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(service);
        }
    }
}
