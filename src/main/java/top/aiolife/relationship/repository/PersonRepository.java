package top.aiolife.relationship.repository;

import org.springframework.data.neo4j.repository.Neo4jRepository;
import org.springframework.data.neo4j.repository.query.Query;
import org.springframework.data.repository.query.Param;
import top.aiolife.relationship.pojo.entity.PersonRelationship;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 人物节点 Repository
 */
public interface PersonRepository extends Neo4jRepository<PersonRelationship, String> {
    @Query("MATCH (p:Person) WHERE p.userId = $userId DETACH DELETE p")
    void eraseByUserId(@Param("userId") Long userId);

    @Query("""
            MATCH (p:Person {id: $id, userId: $userId})
            DETACH DELETE p
            """)
    void deleteOwnedPerson(@Param("id") String id, @Param("userId") Long userId);

    @Query("""
            MATCH (p:Person {id: $id, userId: $userId})
            SET p += $changes
            RETURN p
            """)
    Optional<PersonRelationship> updateOwnedPerson(@Param("id") String id, @Param("userId") Long userId,
                                                    @Param("changes") Map<String, Object> changes);

    @Query("""
            MATCH (p:Person {id: $id, userId: $userId})
            OPTIONAL MATCH (p)-[link:STUDIED_AT]->(:University)
            WHERE link.stage IN $stages
            WITH p, collect(link) AS links
            FOREACH (old IN links | DELETE old)
            WITH p
            UNWIND $studies AS study
            WITH p, study ORDER BY study.id, study.stage
            MERGE (u:University {id: study.id})
            CREATE (p)-[:STUDIED_AT {stage: study.stage}]->(u)
            """)
    void replaceUniversityStudies(@Param("id") String id, @Param("userId") Long userId,
                                  @Param("stages") List<String> stages, @Param("studies") List<Map<String, String>> studies);

    @Query("""
            MATCH (p:Person {id: $id, userId: $userId})
            SET p.companies = $companies
            """)
    void replaceCompanies(@Param("id") String id, @Param("userId") Long userId,
                          @Param("companies") String companies);

    /**
     * 查询用户的所有人物
     */
    List<PersonRelationship> findByUserId(Long userId);

    /**
     * 根据用户ID和姓名查找
     */
    Optional<PersonRelationship> findByUserIdAndName(Long userId, String name);

    /**
     * 搜索人物（模糊匹配姓名）
     */
    @Query("MATCH (p:Person) WHERE p.userId = $userId AND p.name CONTAINS $keyword RETURN p")
    List<PersonRelationship> searchByName(@Param("userId") Long userId, @Param("keyword") String keyword);
}
