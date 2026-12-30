package top.aiolife.record.client;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.system.service.FootprintMapConfigService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BaiduFootprintMapProviderTest {
    private FootprintMapConfigService config;
    private HttpClient http;
    private HttpResponse<String> response;
    private BaiduFootprintMapProvider client;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setup() throws Exception {
        config = mock(FootprintMapConfigService.class);
        when(config.serviceKey()).thenReturn("synthetic-server-key");
        when(config.tileSource())
                .thenReturn(new FootprintMapConfigService.TileSource(
                        FootprintMapConfigService.DEFAULT_TILE_URL,
                        "© OpenStreetMap contributors",
                        "https://www.openstreetmap.org/copyright",
                        "WGS84"));
        when(config.searchEnabled()).thenReturn(true);
        when(config.timeoutMs()).thenReturn(5000);
        http = mock(HttpClient.class);
        response = mock(HttpResponse.class);
        when(http.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(response);
        when(response.statusCode()).thenReturn(200);
        client = new BaiduFootprintMapProvider(
                config, JsonMapper.builderWithJackson2Defaults().build(), http, mock(BaiduMapQuotaStore.class));
    }

    @Test
    void testSearch_使用国测局坐标过滤缺失坐标且不混淆经纬度() throws Exception {
        when(response.body()).thenReturn("""
            {"status":0,"results":[{"name":"住所","address":"地址","city":"杭州","uid":"poi1","location":{"lng":120.1,"lat":30.2}},{"name":"无坐标"}]}
            """);
        var found = client.search("住所", "全国");
        assertEquals(1, found.size());
        assertEquals(120.1, found.getFirst().longitude());
        assertEquals(30.2, found.getFirst().latitude());
        assertEquals("GCJ02", found.getFirst().coordinateSystem());
        var request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).send(request.capture(), any());
        assertEquals("api.map.baidu.com", request.getValue().uri().getHost());
        assertEquals("/place/v2/search", request.getValue().uri().getPath());
        assertTrue(request.getValue().uri().getQuery().contains("ret_coordtype=gcj02ll"));
        assertTrue(request.getValue().uri().getQuery().contains("ak=synthetic-server-key"));
    }

    @Test
    void testGeocode_超长地址不发送到上游() throws Exception {
        var error = assertThrows(ResponseStatusException.class, () -> client.geocode("址".repeat(43)));
        assertEquals(400, error.getStatusCode().value());
        verifyNoInteractions(http);
    }

    @Test
    void testFailure_HTTP成功不代表业务成功或存在有效坐标() {
        for (String body :
                new String[] {"{\"status\":302}", "{\"results\":[]}", "not json", "{\"status\":0,\"result\":{}}"}) {
            when(response.body()).thenReturn(body);
            assertThrows(ResponseStatusException.class, () -> client.geocode("示例地址"));
        }
        when(config.serviceKey()).thenReturn("");
        when(config.searchEnabled()).thenReturn(false);
        assertFalse(client.available());
        assertThrows(ResponseStatusException.class, () -> client.search("住所", "全国"));
    }

    @Test
    void testSearch_配置修改后下一次请求使用新AK() throws Exception {
        when(response.body()).thenReturn("{\"status\":0,\"results\":[]}");
        client.search("住所", "全国");
        when(config.serviceKey()).thenReturn("synthetic-replacement-key");
        client.search("住所", "全国");
        var requests = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http, times(2)).send(requests.capture(), any());
        assertTrue(requests.getAllValues().getLast().uri().getQuery().contains("ak=synthetic-replacement-key"));
    }

    @Test
    void testReverse_上游描述不能移动手工标点() throws Exception {
        when(response.body()).thenReturn("""
            {"status":0,"result":{"formatted_address":"示例地址","location":{"lng":121,"lat":31},"addressComponent":{"city":"杭州","adcode":330106,"town_code":"330106013","town":"翠苑街道"}}}
            """);
        var result = client.reverse(120.1, 30.2);
        assertEquals(120.1, result.longitude());
        assertEquals(30.2, result.latitude());
        assertEquals("330106", result.region().districtCode());
        assertEquals("330106013", result.region().townCode());
        assertEquals("翠苑街道", result.region().townName());
        var request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).send(request.capture(), any());
        assertTrue(request.getValue().uri().getQuery().contains("region_data_source=1"));
    }

    @Test
    void testTimeout_下一次地图调用立即使用新的超时() throws Exception {
        when(response.body()).thenReturn("{\"status\":0,\"results\":[]}");
        when(config.timeoutMs()).thenReturn(1200, 8000);
        client.search("住所", "全国");
        client.search("住所", "全国");
        var requests = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http, times(2)).send(requests.capture(), any());
        assertEquals(
                1200, requests.getAllValues().get(0).timeout().orElseThrow().toMillis());
        assertEquals(
                8000, requests.getAllValues().get(1).timeout().orElseThrow().toMillis());
    }
}
