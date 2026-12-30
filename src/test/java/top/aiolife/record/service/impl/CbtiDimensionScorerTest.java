package top.aiolife.record.service.impl;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CbtiDimensionScorerTest {
    @Test
    void 按维度分组保留阈值及缺失答案默认分() {
        var json = JsonMapper.builder().build();
        var questions = json.readTree("""
          {"questions":[{"id":1,"dimension":"a"},{"id":2,"dimension":"b"},{"id":3,"dimension":"b"},
                        {"id":4,"dimension":"c"},{"id":5,"dimension":"c"}]}
          """);
        var definitions = json.readTree("""
          {"dimensionDefs":[{"code":"a"},{"code":"b"},{"code":"c","levels":{"H":"高"}}]}
          """);
        var scores = CbtiDimensionScorer.score(json, questions, definitions, Map.of(1, 3, 4, 3));
        assertEquals(
                List.of("L", "M", "H"),
                scores.stream().map(item -> item.get("level")).toList());
        assertEquals(
                List.of(3, 4, 5), scores.stream().map(item -> item.get("raw")).toList());
        assertEquals(83, scores.getLast().get("percentage"));
        assertEquals("高", scores.getLast().get("levelDesc"));
    }
}
