package top.aiolife.export.dataset;

import com.alibaba.fastjson2.JSON;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Record;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 可选数据源独立注册。节点、关系及两端节点都必须属于同一用户。 */
@Component
public class RelationshipDatasets implements ExportDatasetContributor {
    private final ObjectProvider<Driver> drivers;
    private final boolean enabled;

    public RelationshipDatasets(
            ObjectProvider<Driver> drivers, @Value("${aio.life.neo4j.enabled:false}") boolean enabled) {
        this.drivers = drivers;
        this.enabled = enabled;
    }

    public List<ExportDataset> datasets() {
        return List.of(new GraphDataset());
    }

    private final class GraphDataset implements ExportDataset {
        public String key() {
            return "relationship_nodes";
        }

        public String title() {
            return "人物档案";
        }

        public String source() {
            return "NEO4J";
        }

        public boolean available() {
            return enabled;
        }

        public List<String> menus() {
            return List.of("/relationship/graph");
        }

        private final List<ExportColumn> columns = Arrays.stream(new String[][] {
                    {"id", "人物ID"},
                    {"name", "姓名"},
                    {"category", "分类"},
                    {"description", "简介"},
                    {"tags", "标签"},
                    {"birthday", "生日"},
                    {"phone", "电话"},
                    {"email", "邮箱"},
                    {"primarySchool", "小学"},
                    {"juniorHighSchool", "初中学校"},
                    {"highSchool", "高中学校"},
                    {"undergraduateSchool", "本科学校"},
                    {"mastersSchool", "硕士学校"},
                    {"doctoralSchool", "博士学校"},
                    {"companies", "公司经历"},
                    {"socialLinks", "社交链接"},
                    {"notes", "备注"},
                    {"createdAt", "创建时间"},
                    {"updatedAt", "更新时间"},
                    {"relationships", "人物关系"},
                    {"relationshipDetails", "关系明细"}
                })
                .map(f -> new ExportColumn(f[0], f[1], "TEXT"))
                .toList();

        public List<ExportColumn> columns() {
            return columns;
        }

        public List<Map<String, Object>> readBatch(long ownerId, String cursor, int limit) {
            if (!enabled) {
                throw new IllegalStateException("Relationship source disabled");
            }
            if (limit < 1 || limit > 1000) {
                throw new IllegalArgumentException("Invalid batch size");
            }
            Driver driver = drivers.getIfAvailable();
            if (driver == null) {
                throw new IllegalStateException("Relationship source unavailable");
            }
            // 先按人物分页，再聚合双向关联，保留无关系的人物和每条关系的原始方向。
            String query = """
                    MATCH (p:Person {userId: $owner}) WHERE $cursor = '' OR p.id > $cursor
                    WITH p ORDER BY p.id LIMIT $limit
                    OPTIONAL MATCH (p)-[r:RELATES_TO {userId: $owner}]-(other:Person {userId: $owner})
                    WITH p, r ORDER BY p.id, elementId(r)
                    WITH p, collect(CASE WHEN r IS NOT NULL THEN {
                        id: elementId(r), sourceId: startNode(r).id, targetId: endNode(r).id,
                        sourceName: startNode(r).name, targetName: endNode(r).name,
                        relationType: r.relationType, direction: r.direction, description: r.description,
                        tags: r.tags, createdAt: toString(r.createdAt)
                    } END) AS relationshipDetails
                    RETURN p.id AS id, p.name AS name, p.category AS category,
                           p.description AS description, p.tags AS tags, p.birthday AS birthday,
                           p.phone AS phone, p.email AS email, p.primarySchool AS primarySchool,
                           p.juniorHighSchool AS juniorHighSchool, p.highSchool AS highSchool,
                           p.undergraduateSchool AS undergraduateSchool, p.mastersSchool AS mastersSchool,
                           p.doctoralSchool AS doctoralSchool, coalesce(p.companies, '[]') AS companies,
                           p.socialLinks AS socialLinks, p.notes AS notes, p.createdAt AS createdAt,
                           p.updatedAt AS updatedAt, relationshipDetails
                    ORDER BY id
                    """;
            try (var session = driver.session()) {
                Map<String, Object> parameters =
                        Map.of("owner", ownerId, "cursor", cursor == null ? "" : cursor, "limit", limit);
                return session.executeRead(tx -> tx.run(query, parameters).list(this::row));
            }
        }

        private Map<String, Object> row(Record record) {
            Map<String, Object> row = new LinkedHashMap<>(record.asMap());
            var details = record.get("relationshipDetails").asList(value -> value.asMap());
            if (details.isEmpty()) {
                row.remove("relationshipDetails");
            } else {
                row.put(
                        "relationships",
                        details.stream()
                                .map(edge -> Objects.toString(edge.get("sourceName"), "")
                                        + ("双向".equals(edge.get("direction")) ? " ↔ " : " → ")
                                        + Objects.toString(edge.get("targetName"), "")
                                        + "（" + Objects.toString(edge.get("relationType"), "") + "）")
                                .collect(Collectors.joining("；")));
                row.put("relationshipDetails", JSON.toJSONString(details));
            }
            return row;
        }
    }
}
