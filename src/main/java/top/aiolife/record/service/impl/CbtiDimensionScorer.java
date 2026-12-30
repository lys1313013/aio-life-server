package top.aiolife.record.service.impl;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** 按题库维度分组计分，缺失答案取中间值。 */
final class CbtiDimensionScorer {
    private CbtiDimensionScorer() {}

    static List<Map<String, Object>> score(
            ObjectMapper objectMapper, JsonNode qRoot, JsonNode dRoot, Map<Integer, Integer> answers) {
        List<Map<String, Object>> dimensionDefs = objectMapper.convertValue(
                dRoot.get("dimensionDefs"), new TypeReference<List<Map<String, Object>>>() {});

        List<Map<String, Object>> questions =
                objectMapper.convertValue(qRoot.get("questions"), new TypeReference<List<Map<String, Object>>>() {});

        Map<String, List<Map<String, Object>>> byDim = new HashMap<>();
        for (Map<String, Object> q : questions) {
            Object dim = q.get("dimension");
            if (dim == null) {
                continue;
            }
            byDim.computeIfAbsent(String.valueOf(dim), k -> new ArrayList<>()).add(q);
        }

        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> def : dimensionDefs) {
            String code = String.valueOf(def.get("code"));
            List<Map<String, Object>> dimQuestions = byDim.getOrDefault(code, List.of());
            int max = dimQuestions.size() * 3;
            int raw = 0;
            for (Map<String, Object> q : dimQuestions) {
                int id = ((Number) q.get("id")).intValue();
                raw += answers != null && answers.get(id) != null ? answers.get(id) : 2;
            }
            int percentage = max <= 0 ? 0 : (int) Math.round(raw * 100.0 / max);
            String level = rawToLevel(raw);
            int levelNum = levelToNum(level);

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("code", code);
            item.put("name", def.get("name"));
            item.put("model", def.get("model"));
            item.put("modelName", def.get("modelName"));
            item.put("raw", raw);
            item.put("max", max);
            item.put("level", level);
            item.put("levelNum", levelNum);
            item.put("percentage", percentage);
            Object levels = def.get("levels");
            if (levels instanceof Map<?, ?> m) {
                item.put("levelDesc", m.get(level));
            }
            result.add(item);
        }
        return result;
    }

    private static String rawToLevel(int raw) {
        if (raw <= 3) {
            return "L";
        }
        if (raw == 4) {
            return "M";
        }
        return "H";
    }

    private static int levelToNum(String level) {
        if (Objects.equals(level, "L")) {
            return 0;
        }
        if (Objects.equals(level, "M")) {
            return 1;
        }
        return 2;
    }
}
