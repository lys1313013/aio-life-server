package top.aiolife.relationship.service.impl;

import com.alibaba.fastjson2.JSON;
import lombok.RequiredArgsConstructor;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Record;
import org.neo4j.driver.Result;
import org.neo4j.driver.Session;
import org.neo4j.driver.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.id.IdCodec;
import top.aiolife.relationship.enums.UniversityStage;
import top.aiolife.relationship.pojo.entity.PersonCompany;
import top.aiolife.relationship.pojo.entity.PersonRelationship;
import top.aiolife.relationship.pojo.entity.PersonWithRelationships;
import top.aiolife.relationship.repository.PersonRepository;
import top.aiolife.relationship.service.IPersonService;
import top.aiolife.system.pojo.entity.UniversityEntity;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * 人物 Service 实现
 */
@Service
@ConditionalOnProperty(name = "aio.life.neo4j.enabled", havingValue = "true", matchIfMissing = false)
@RequiredArgsConstructor
public class PersonServiceImpl implements IPersonService {

    private final PersonRepository personRepository;
    private final Driver driver;
    private final UniversityService universityService;

    @Override
    public List<PersonRelationship> getAllPersons(Long userId) {
        return personRepository.findByUserId(userId);
    }

    @Override
    public Optional<PersonRelationship> getPersonById(Long userId, String personId) {
        return personRepository.findById(personId);
    }

    @Override
    public List<PersonRelationship> searchPersons(Long userId, String keyword) {
        return personRepository.searchByName(userId, keyword);
    }

    @Override
    @Transactional("neo4jTransactionManager")
    public PersonRelationship createPerson(PersonRelationship person, Map<UniversityStage, String> universityIds,
                                           List<PersonCompany> companies) {
        person.setId(UUID.randomUUID().toString());
        person.setCreatedAt(LocalDateTime.now());
        person.setUpdatedAt(LocalDateTime.now());
        return savePerson(person, universityIds, companies);
    }

    @Override
    @Transactional("neo4jTransactionManager")
    public PersonRelationship updatePerson(Long userId, PersonRelationship person,
                                           Map<UniversityStage, String> universityIds, List<PersonCompany> companies) {
        PersonRelationship existing = personRepository.findById(person.getId())
                .orElseThrow(() -> new RuntimeException("人物不存在"));
        if (!existing.getUserId().equals(userId)) {
            throw new RuntimeException("无权操作该人物");
        }
        person.setCreatedAt(existing.getCreatedAt());
        person.setUpdatedAt(LocalDateTime.now());
        return savePerson(person, universityIds, companies);
    }

    @Override
    public void deletePerson(Long userId, String personId) {
        PersonRelationship existing = personRepository.findById(personId)
                .orElseThrow(() -> new RuntimeException("人物不存在"));
        if (!existing.getUserId().equals(userId)) {
            throw new RuntimeException("无权操作该人物");
        }
        personRepository.deleteOwnedPerson(personId, userId);
    }

    private PersonRelationship savePerson(PersonRelationship person, Map<UniversityStage, String> universityIds,
                                          List<PersonCompany> companies) {
        Map<String, UniversityEntity> entries = universityService.findCatalogEntries(universityIds.values());
        Map<UniversityStage, UniversityEntity> selected = new EnumMap<>(UniversityStage.class);
        universityIds.forEach((stage, id) -> {
            UniversityEntity university = entries.get(id);
            if (university == null) {
                throw new ApiException(ResponseCodeConst.PARAM_FAIL, "学校不在高校目录中");
            }
            selected.put(stage, university);
        });

        Map<UniversityStage, String> names = new EnumMap<>(UniversityStage.class);
        names.put(UniversityStage.UNDERGRADUATE, person.getUndergraduateSchool());
        names.put(UniversityStage.MASTERS, person.getMastersSchool());
        names.put(UniversityStage.DOCTORAL, person.getDoctoralSchool());
        names.keySet().removeAll(selected.keySet());
        names.values().removeIf(Objects::isNull);
        Map<String, UniversityEntity> exactMatches = universityService.findUniqueNames(names.values());
        names.forEach((stage, name) -> {
            UniversityEntity university = exactMatches.get(name);
            if (university != null) {
                selected.put(stage, university);
            }
        });

        List<Map<String, String>> studies = new ArrayList<>();
        selected.forEach((stage, university) -> {
            switch (stage) {
                case UNDERGRADUATE -> person.setUndergraduateSchool(university.getName());
                case MASTERS -> person.setMastersSchool(university.getName());
                case DOCTORAL -> person.setDoctoralSchool(university.getName());
            }
            studies.add(Map.of("id", IdCodec.encode(university.getId()), "stage", stage.name()));
        });
        PersonRelationship saved = personRepository.save(person);
        personRepository.replaceUniversityStudies(saved.getId(), saved.getUserId(), studies);
        if (companies != null) {
            personRepository.replaceCompanies(saved.getId(), saved.getUserId(), JSON.toJSONString(companies));
        }
        return saved;
    }

    private String toString(Value value) {
        // Value.toString() 会给字符串带 Cypher 风格的双引号，需先 asObject() 解包
        if (value == null || value.isNull()) return null;
        Object obj = value.asObject();
        return obj == null ? null : obj.toString();
    }

    public Map<String, Object> getGraphData(Long userId) {
        List<Map<String, Object>> nodes = new ArrayList<>();
        List<Map<String, Object>> edges = new ArrayList<>();

        try (Session session = driver.session()) {
            Result personResult = session.run(
                "MATCH (p:Person {userId: $userId}) RETURN p.id as id, p.name as name, p.avatar as avatar, p.category as category",
                Map.of("userId", userId)
            );

            while (personResult.hasNext()) {
                Record record = personResult.next();
                Map<String, Object> node = new HashMap<>();
                node.put("id", record.get("id").asString());
                node.put("name", record.get("name").isNull() ? "" : record.get("name").asString());
                node.put("avatar", record.get("avatar").isNull() ? null : record.get("avatar").asString());
                node.put("category", record.get("category").isNull() ? null : record.get("category").asString());
                nodes.add(node);
            }

            Result relResult = session.run(
                "MATCH (p1:Person {userId: $userId})-[r:RELATES_TO]->(p2:Person {userId: $userId}) RETURN p1.id as source, p2.id as target, r.relationType as relationType, r.direction as direction, r.description as description",
                Map.of("userId", userId)
            );

            while (relResult.hasNext()) {
                Record record = relResult.next();
                Map<String, Object> edge = new HashMap<>();
                edge.put("source", record.get("source").asString());
                edge.put("target", record.get("target").asString());
                edge.put("relationType", record.get("relationType").isNull() ? "" : record.get("relationType").asString());
                edge.put("direction", RelationshipDirection.resolve(
                        record.get("relationType").asString(null), record.get("direction").asString(null)));
                edge.put("description", record.get("description").isNull() ? "" : record.get("description").asString());
                edges.add(edge);
            }
        }

        Map<String, Object> result = new HashMap<>();
        result.put("nodes", nodes);
        result.put("edges", edges);
        return result;
    }

    public PersonWithRelationships getPersonWithRelationships(Long userId, String personId) {
        try (Session session = driver.session()) {
            Result personResult = session.run(
                """
                MATCH (p:Person {id: $id, userId: $userId})
                OPTIONAL MATCH (p)-[study:STUDIED_AT]->(u:University)
                RETURN p, collect(study { .stage, universityId: u.id }) AS studies
                """,
                Map.of("id", personId, "userId", userId)
            );

            if (!personResult.hasNext()) {
                return null;
            }

            Record row = personResult.single();
            var personNode = row.get("p").asNode();
            PersonWithRelationships result = new PersonWithRelationships();
            result.setId(personNode.get("id").asString());
            result.setUserId(personNode.get("userId").asLong());
            result.setName(toString(personNode.get("name")));
            result.setAvatar(toString(personNode.get("avatar")));
            result.setCategory(toString(personNode.get("category")));
            result.setDescription(toString(personNode.get("description")));
            result.setTags(toString(personNode.get("tags")));
            result.setBirthday(toString(personNode.get("birthday")));
            result.setPhone(toString(personNode.get("phone")));
            result.setEmail(toString(personNode.get("email")));
            result.setPrimarySchool(toString(personNode.get("primarySchool")));
            result.setJuniorHighSchool(toString(personNode.get("juniorHighSchool")));
            result.setHighSchool(toString(personNode.get("highSchool")));
            result.setUndergraduateSchool(toString(personNode.get("undergraduateSchool")));
            result.setMastersSchool(toString(personNode.get("mastersSchool")));
            result.setDoctoralSchool(toString(personNode.get("doctoralSchool")));
            applyUniversityDetails(result, row.get("studies").asList(Value::asMap));
            result.setCompanies(JSON.parseArray(personNode.get("companies").asString("[]"), PersonCompany.class));
            result.setSocialLinks(toString(personNode.get("socialLinks")));
            result.setNotes(toString(personNode.get("notes")));
            result.setCreatedAt(toString(personNode.get("createdAt")));
            result.setUpdatedAt(toString(personNode.get("updatedAt")));

            Result relResult = session.run(
                "MATCH (p:Person {id: $id, userId: $userId})-[r:RELATES_TO]-(other:Person {userId: $userId}) RETURN r, other",
                Map.of("id", personId, "userId", userId)
            );

            List<PersonWithRelationships.RelationshipDetail> relationships = new ArrayList<>();
            while (relResult.hasNext()) {
                Record relRecord = relResult.next();
                var rel = relRecord.get("r").asRelationship();
                var other = relRecord.get("other").asNode();

                PersonWithRelationships.RelationshipDetail rd = new PersonWithRelationships.RelationshipDetail();
                rd.setId(rel.elementId());
                rd.setRelationType(toString(rel.get("relationType")));
                rd.setDirection(RelationshipDirection.resolve(rd.getRelationType(), toString(rel.get("direction"))));
                rd.setDescription(toString(rel.get("description")));
                rd.setTags(toString(rel.get("tags")));
                rd.setCreatedAt(toString(rel.get("createdAt")));

                PersonWithRelationships.PersonBasic target = new PersonWithRelationships.PersonBasic();
                target.setId(other.get("id").asString());
                target.setName(toString(other.get("name")));
                target.setAvatar(toString(other.get("avatar")));
                target.setCategory(toString(other.get("category")));
                rd.setTarget(target);

                relationships.add(rd);
            }
            result.setRelationships(relationships);

            return result;
        }
    }

    private void applyUniversityDetails(PersonWithRelationships person, List<Map<String, Object>> studies) {
        Map<UniversityStage, String> ids = new EnumMap<>(UniversityStage.class);
        for (Map<String, Object> study : studies) {
            ids.put(UniversityStage.valueOf((String) study.get("stage")), (String) study.get("universityId"));
        }
        Map<String, UniversityEntity> entries = universityService.findCatalogEntries(ids.values());
        ids.forEach((stage, id) -> {
            UniversityEntity university = entries.get(id);
            if (university == null) {
                return;
            }
            switch (stage) {
                case UNDERGRADUATE -> {
                    person.setUndergraduateSchoolId(id);
                    person.setUndergraduateSchool(university.getName());
                }
                case MASTERS -> {
                    person.setMastersSchoolId(id);
                    person.setMastersSchool(university.getName());
                }
                case DOCTORAL -> {
                    person.setDoctoralSchoolId(id);
                    person.setDoctoralSchool(university.getName());
                }
            }
        });
    }
}
