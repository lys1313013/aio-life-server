package top.aiolife.record.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.query.QueryOrder;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.record.mapper.IMbtiResultMapper;
import top.aiolife.record.pojo.entity.MbtiResultEntity;
import top.aiolife.record.pojo.req.MbtiResultSaveReq;
import top.aiolife.record.pojo.vo.MbtiResultDetailVO;
import top.aiolife.record.service.IMbtiResultService;
import top.aiolife.system.service.IntegrationSystemConfigService;

/**
 * MBTI测试结果服务实现
 *
 * @author Lys
 * @date 2026-03-23
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MbtiResultServiceImpl extends ServiceImpl<IMbtiResultMapper, MbtiResultEntity>
        implements IMbtiResultService {

    private static final String OWNER_KEY = "mbti:test:owner:";
    private static final long TEST_TTL_DAYS = 7;

    private final RestClient restClient;
    private final IntegrationSystemConfigService configuration;
    private final ObjectMapper objectMapper;
    private final RedisUtil redis;

    @Override
    public Map<String, Object> createTest(long userId) {
        var settings = configuration.mbti();
        if (settings.apiKey() == null || settings.apiKey().isBlank()) {
            throw new ApiException(ResponseCodeConst.COMMON_FAIL, "请管理员在系统配置中填写 MBTI API Key");
        }

        var url = UriComponentsBuilder.fromUriString(settings.baseUrl())
                .path("/v1/new_test")
                .queryParam("api_key", "{key}")
                .queryParam("lang", "cn")
                .encode()
                .buildAndExpand(settings.apiKey())
                .toUri();
        var response = request("创建", url);
        if (response == null
                || !(response.get("data") instanceof Map<?, ?> data)
                || !(data.get("test_id") instanceof String testId)
                || !validTestId(testId)
                || !redis.setIfAbsent(OWNER_KEY + testId, Long.toString(userId), TEST_TTL_DAYS, TimeUnit.DAYS)) {
            throw new ApiException(ResponseCodeConst.COMMON_FAIL, "创建测试失败，请稍后重试或联系管理员检查接口配置");
        }

        Map<String, Object> result = new HashMap<>();
        result.put("testId", testId);
        result.put("testUrl", data.get("test_url"));
        result.put("success", true);
        return result;
    }

    @Override
    public Map<String, Object> checkTest(long userId, String testId) {
        requireOwner(userId, testId);
        var settings = configuration.mbti();
        if (settings.apiKey() == null || settings.apiKey().isBlank()) {
            return Map.of("success", false, "message", "请管理员在系统配置中填写 MBTI API Key");
        }

        var url = UriComponentsBuilder.fromUriString(settings.baseUrl())
                .path("/v1/check_test")
                .queryParam("api_key", "{key}")
                .queryParam("test_id", "{id}")
                .encode()
                .buildAndExpand(settings.apiKey(), testId)
                .toUri();
        var response = request("查询", url);
        if (response == null || !response.containsKey("data")) {
            return Map.of("success", false, "message", "查询结果失败，请稍后重试或联系管理员检查接口配置");
        }

        Map<String, Object> result = new HashMap<>();
        result.put("success", true);
        result.put("data", response.get("data"));
        if (response.get("data") instanceof Map<?, ?> data && data.containsKey("prediction")) {
            result.put("mbtiType", data.get("prediction"));
            result.put("predictions", data.get("predictions"));
            result.put("traitOrderConscious", data.get("trait_order_conscious"));
            result.put("traitOrderShadow", data.get("trait_order_shadow"));
            result.put("matches", data.get("matches"));
            result.put("resultsPage", data.get("results_page"));
        }
        return result;
    }

    private static boolean validTestId(String testId) {
        return testId != null && !testId.isBlank() && testId.length() <= 255;
    }

    private void requireOwner(long userId, String testId) {
        if (!validTestId(testId) || !Long.toString(userId).equals(redis.get(OWNER_KEY + testId))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "测试已失效或无权访问，请重新测试");
        }
    }

    /** 上游 URL 含密钥，响应和异常可能含测试数据。未取得 HTTP 状态码时记为 0。 */
    private Map<String, Object> request(String operation, URI url) {
        long start = System.nanoTime();
        int status = 0;
        try {
            var response = restClient
                    .get()
                    .uri(url)
                    .retrieve()
                    .toEntity(new ParameterizedTypeReference<Map<String, Object>>() {});
            status = response.getStatusCode().value();
            return response.getStatusCode().is2xxSuccessful() ? response.getBody() : null;
        } catch (RestClientResponseException e) {
            status = e.getStatusCode().value();
            return null;
        } catch (RestClientException e) {
            return null;
        } finally {
            log.info(
                    "MBTI{} status={} durationMs={}",
                    operation,
                    status,
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
        }
    }

    private void saveResult(MbtiResultEntity result) {
        // 同一 testId 幂等保存，避免前端自动保存与手动保存重复插入
        LambdaQueryWrapper<MbtiResultEntity> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(MbtiResultEntity::getUserId, result.getUserId());
        queryWrapper.eq(MbtiResultEntity::getTestId, result.getTestId());
        MbtiResultEntity existing = this.getOne(queryWrapper);
        if (existing != null) {
            result.setId(existing.getId());
            result.fillUpdateCommonField(result.getUserId());
            this.updateById(result);
            return;
        }
        this.save(result);
    }

    @Override
    public void saveResult(long userId, MbtiResultSaveReq req) {
        requireOwner(userId, req.getTestId());
        MbtiResultEntity entity = new MbtiResultEntity();
        entity.setUserId(userId);
        entity.setTestId(req.getTestId());
        entity.setMbtiType(req.getMbtiType());
        entity.setResultsPage(req.getResultsPage());

        try {
            Map<String, Object> rawData = new HashMap<>();
            rawData.put("predictions", req.getPredictions());
            rawData.put("traitOrderConscious", req.getTraitOrderConscious());
            rawData.put("traitOrderShadow", req.getTraitOrderShadow());
            rawData.put("matches", req.getMatches());
            entity.setRawResult(objectMapper.writeValueAsString(rawData));
        } catch (JacksonException e) {
            throw new ApiException(ResponseCodeConst.COMMON_FAIL, "保存测试结果失败");
        }

        entity.fillCreateCommonField(userId);
        saveResult(entity);
    }

    @Override
    public List<MbtiResultEntity> getUserHistory(Long userId) {
        LambdaQueryWrapper<MbtiResultEntity> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(MbtiResultEntity::getUserId, userId);
        QueryOrder.descNullsLast(queryWrapper, MbtiResultEntity::getCreateTime, MbtiResultEntity::getId);
        return this.list(queryWrapper);
    }

    @Override
    public MbtiResultDetailVO getDetailForUser(long userId, long id) {
        MbtiResultEntity result = this.getById(id);
        if (result == null || result.getUserId() == null || !result.getUserId().equals(userId)) {
            throw new ApiException(ResponseCodeConst.COMMON_FAIL, "记录不存在或无权限");
        }

        MbtiResultDetailVO response = new MbtiResultDetailVO();
        response.setId(result.getId());
        response.setTestId(result.getTestId());
        response.setMbtiType(result.getMbtiType());
        response.setResultsPage(result.getResultsPage());
        response.setCreateTime(result.getCreateTime());
        try {
            if (result.getRawResult() != null) {
                var rawData = objectMapper.readTree(result.getRawResult());
                response.setPredictions(rawData.get("predictions"));
                response.setTraitOrderConscious(rawData.get("traitOrderConscious"));
                response.setTraitOrderShadow(rawData.get("traitOrderShadow"));
                response.setMatches(rawData.get("matches"));
            }
        } catch (JacksonException e) {
            log.warn("解析 MBTI 历史结果失败");
        }
        return response;
    }

    @Override
    public boolean deleteResult(Long id, Long userId) {
        MbtiResultEntity entity = this.getById(id);
        if (entity == null || entity.getUserId() == null || !entity.getUserId().equals(userId)) {
            return false;
        }
        return this.removeById(id);
    }

    @Override
    public void deleteResultForUser(long userId, long id) {
        if (!deleteResult(id, userId)) {
            throw new ApiException(ResponseCodeConst.COMMON_FAIL, "记录不存在或无权限");
        }
    }
}
