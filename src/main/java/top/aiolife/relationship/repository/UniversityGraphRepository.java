package top.aiolife.relationship.repository;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.neo4j.driver.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.stereotype.Repository;
import top.aiolife.relationship.enums.UniversityStage;
import top.aiolife.relationship.pojo.vo.UniversityPersonVO;

@Repository
@ConditionalOnProperty(name = "aio.life.neo4j.enabled", havingValue = "true")
@RequiredArgsConstructor
public class UniversityGraphRepository {
    private final Neo4jClient neo4j;

    public List<UniversityPersonVO> findPeople(Long userId, String universityId) {
        return List.copyOf(neo4j.query("""
                MATCH (u:University {id: $universityId})<-[study:STUDIED_AT]-(p:Person {userId: $userId})
                RETURN p.id AS id, p.name AS name, collect(DISTINCT study.stage) AS stages
                ORDER BY name, id
                """)
                .bindAll(Map.of("userId", userId, "universityId", universityId))
                .fetchAs(UniversityPersonVO.class)
                .mappedBy((types, row) -> {
                    List<String> stages = row.get("stages").asList(Value::asString);
                    var person = new UniversityPersonVO();
                    person.setId(row.get("id").asString());
                    person.setName(row.get("name").asString(""));
                    person.setStages(Arrays.stream(UniversityStage.values())
                            .filter(stage -> stages.contains(stage.name()))
                            .map(UniversityStage::getLabel)
                            .toList());
                    return person;
                })
                .all());
    }
}
