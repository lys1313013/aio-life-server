package top.aiolife.relationship;

import cn.dev33.satoken.stp.StpUtil;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.Driver;
import org.neo4j.driver.GraphDatabase;
import org.springframework.boot.data.neo4j.autoconfigure.DataNeo4jAutoConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.config.JsonConfig;
import top.aiolife.config.Neo4jConfig;
import top.aiolife.core.web.CurrentUserIdArgumentResolver;
import top.aiolife.export.dataset.RelationshipDatasets;
import top.aiolife.relationship.api.RelationshipController;
import top.aiolife.relationship.pojo.entity.RelatesToRelationship;
import top.aiolife.relationship.pojo.req.RelationshipUpdateReq;
import top.aiolife.relationship.repository.PersonRepository;
import top.aiolife.relationship.repository.RelationshipRepository;
import top.aiolife.relationship.repository.UniversityGraphRepository;
import top.aiolife.relationship.service.IPersonService;
import top.aiolife.relationship.service.impl.PersonServiceImpl;
import top.aiolife.relationship.service.impl.RelationshipServiceImpl;
import top.aiolife.relationship.service.impl.UniversityService;
import top.aiolife.system.mapper.UniversityMapper;
import top.aiolife.system.pojo.entity.UniversityEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 在隔离 Neo4j 验证图谱读写和增量迁移。 */
@Tag("integration")
class RelationshipElementIdIntegrationTest {
    private static final GenericContainer<?> NEO4J = new GenericContainer<>(
                    System.getProperty("aio.life.test.neo4j.image", "neo4j:5.26.0"))
            .withEnv("NEO4J_AUTH", "none")
            .withEnv("NEO4J_server_memory_heap_initial__size", "128m")
            .withEnv("NEO4J_server_memory_heap_max__size", "256m")
            .withEnv("NEO4J_server_memory_pagecache_size", "64m")
            .withExposedPorts(7687)
            .waitingFor(Wait.forLogMessage(".*Started\\.\\n", 1))
            .withStartupTimeout(Duration.ofMinutes(3));
    private static final long UNIVERSITY_ID = 240000000000000003L;
    private static Driver driver;
    private static UniversityMapper universities;

    @EnableTransactionManagement
    static class GraphTransactions {}

    private static AnnotationConfigApplicationContext graphContext;
    private final JsonMapper json = JsonConfig.apiMapper();
    private RelationshipServiceImpl relationships;
    private MockMvc mvc;

    @BeforeAll
    static void startNeo4j() {
        NEO4J.start();
        driver = GraphDatabase.driver("bolt://" + NEO4J.getHost() + ":" + NEO4J.getMappedPort(7687), AuthTokens.none());
        driver.verifyConnectivity();
        graphContext = new AnnotationConfigApplicationContext();
        graphContext
                .getEnvironment()
                .getPropertySources()
                .addFirst(new MapPropertySource("graphTest", Map.of("aio.life.neo4j.enabled", "true")));
        graphContext.registerBean(Driver.class, () -> driver, bean -> bean.setDestroyMethodName(""));
        universities = mock(UniversityMapper.class);
        graphContext.registerBean(UniversityMapper.class, () -> universities);
        graphContext.register(
                Neo4jConfig.class,
                DataNeo4jAutoConfiguration.class,
                GraphTransactions.class,
                UniversityGraphRepository.class,
                UniversityService.class,
                PersonServiceImpl.class);
        graphContext.refresh();
    }

    @AfterAll
    static void stopNeo4j() {
        if (graphContext != null) {
            graphContext.close();
        }
        if (driver != null) {
            driver.close();
        }
        NEO4J.stop();
    }

    @BeforeEach
    void setup() {
        reset(universities);
        try (var session = driver.session()) {
            session.run("MATCH (n) DETACH DELETE n").consume();
            session.run("CREATE (:Person {id:'source', userId:1, name:'来源'}), "
                            + "(:Person {id:'target', userId:1, name:'目标'}), "
                            + "(:Person {id:'foreign', userId:2, name:'其他用户'})")
                    .consume();
        }
        var persons = graphContext.getBean(IPersonService.class);
        var universityService = graphContext.getBean(UniversityService.class);
        relationships =
                new RelationshipServiceImpl(mock(RelationshipRepository.class), mock(PersonRepository.class), driver);
        mvc = MockMvcBuilders.standaloneSetup(new RelationshipController(persons, relationships, universityService))
                .setCustomArgumentResolvers(new CurrentUserIdArgumentResolver())
                .setMessageConverters(new JacksonJsonHttpMessageConverter(json))
                .build();
    }

    @Test
    void 旧学校迁入本科且六个可选字段通过人物接口往返() throws Exception {
        var fields = Map.of(
                "primarySchool",
                "模拟小学",
                "juniorHighSchool",
                "模拟初中",
                "highSchool",
                "模拟高中",
                "undergraduateSchool",
                "模拟本科",
                "mastersSchool",
                "模拟硕士",
                "doctoralSchool",
                "模拟博士");
        String migration = Files.readString(Path.of("neo4j/migrations/V20261119_01__split_person_school.cypher"));
        try (var session = driver.session()) {
            session.run("""
                    MATCH (source:Person {id:'source'}), (target:Person {id:'target'})
                    SET source.school='原有学校', target.school='另一所学校',
                        target.undergraduateSchool='已填写本科', target.highSchool='已填写高中'
                    """).consume();
            var first = session.run(migration).single();
            assertEquals(1, first.get("migrated").asInt());
            assertEquals(1, first.get("conflicts").asInt());
            var second = session.run(migration).single();
            assertEquals(0, second.get("migrated").asInt());
            assertEquals(1, second.get("conflicts").asInt());
            var stored = session.run("""
                    MATCH (source:Person {id:'source'}), (target:Person {id:'target'})
                    RETURN source.school AS legacy, target.school AS conflict,
                           target.undergraduateSchool AS bachelor, target.highSchool AS highSchool
                    """).single();
            assertTrue(stored.get("legacy").isNull());
            assertEquals("另一所学校", stored.get("conflict").asString());
            assertEquals("已填写本科", stored.get("bachelor").asString());
            assertEquals("已填写高中", stored.get("highSchool").asString());
        }

        try (var auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(1L);
            auth.when(StpUtil::getLoginIdAsString).thenReturn("1");
            var detail = json.readTree(mvc.perform(get("/relationships/persons/source"))
                            .andExpect(status().isOk())
                            .andReturn()
                            .getResponse()
                            .getContentAsString())
                    .path("data");
            assertEquals("原有学校", detail.path("undergraduateSchool").asString());
            assertFalse(detail.has("school"));

            var request = json.createObjectNode().put("name", "测试人物");
            fields.forEach(request::put);
            var created = json.readTree(mvc.perform(post("/relationships/persons")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(request.toString()))
                            .andExpect(status().isOk())
                            .andReturn()
                            .getResponse()
                            .getContentAsString())
                    .path("data");
            assertFalse(created.path("id").asString().isBlank());
            String url = "/relationships/persons/" + created.path("id").asString();
            var saved = json.readTree(mvc.perform(get(url))
                            .andExpect(status().isOk())
                            .andReturn()
                            .getResponse()
                            .getContentAsString())
                    .path("data");
            fields.forEach((key, value) -> assertEquals(value, saved.path(key).asString(), key));

            request.put("doctoralSchool", "");
            request.put("mastersSchool", " 更新后的硕士学校 ");
            mvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content(request.toString()))
                    .andExpect(status().isOk());
            var updated = json.readTree(mvc.perform(get(url))
                            .andExpect(status().isOk())
                            .andReturn()
                            .getResponse()
                            .getContentAsString())
                    .path("data");
            assertTrue(updated.path("doctoralSchool").isNull());
            assertEquals("更新后的硕士学校", updated.path("mastersSchool").asString());
            assertEquals("模拟本科", updated.path("undergraduateSchool").asString());

            var exports = new RelationshipDatasets(graphContext.getBeanProvider(Driver.class), true);
            var exported = exports.datasets().getFirst().readBatch(1L, "", 10).stream()
                    .filter(row -> created.path("id").asString().equals(row.get("id")))
                    .findFirst()
                    .orElseThrow();
            assertEquals("模拟本科", exported.get("undergraduateSchool"));
            assertEquals("更新后的硕士学校", exported.get("mastersSchool"));
            assertNull(exported.get("doctoralSchool"));
            assertFalse(exported.containsKey("school"));
        }
    }

    @Test
    void 高校目录按学段建立关联并只反查当前用户人物() throws Exception {
        var university = new UniversityEntity();
        university.setId(UNIVERSITY_ID);
        university.setName("模拟大学");
        when(universities.selectById(UNIVERSITY_ID)).thenReturn(university);
        when(universities.selectByIds(List.of(UNIVERSITY_ID))).thenReturn(List.of(university));
        String id = Long.toString(UNIVERSITY_ID);
        String universityUrl = "/relationships/universities/" + id;
        String migration = Files.readString(Path.of("neo4j/migrations/V20261201_01__link_person_universities.cypher"));
        String[] statements = migration.split(";", 3);
        try (var session = driver.session()) {
            session.run(statements[0]).consume();
            session.run("""
                    MATCH (source:Person {id:'source'}), (target:Person {id:'target'}),
                          (foreign:Person {id:'foreign'})
                    SET source.undergraduateSchool=' 模拟大学 ', target.mastersSchool='无法匹配',
                        foreign.doctoralSchool='模拟大学'
                    """).consume();
            Map<String, Object> params = Map.of("catalog", List.of(List.of("模拟大学", id)));
            var first = session.run(statements[1], params).single();
            assertEquals(2, first.get("linked").asInt());
            assertEquals(1, first.get("unmatched").asInt());
            assertEquals(
                    0, session.run(statements[1], params).single().get("linked").asInt());
        }

        try (var auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsString).thenReturn("1");
            var roster = readData(mvc.perform(get(universityUrl)).andExpect(status().isOk()));
            assertEquals(id, roster.path("id").asString());
            assertEquals(1, roster.path("people").size());
            assertEquals("source", roster.at("/people/0/id").asString());
            assertEquals("本科", roster.at("/people/0/stages/0").asString());

            var person =
                    readData(mvc.perform(get("/relationships/persons/source")).andExpect(status().isOk()));
            assertEquals(id, person.path("undergraduateSchoolId").asString());
            assertEquals("模拟大学", person.path("undergraduateSchool").asString());

            var target =
                    readData(mvc.perform(get("/relationships/persons/target")).andExpect(status().isOk()));
            assertEquals("无法匹配", target.path("mastersSchool").asString());
            assertTrue(target.path("mastersSchoolId").isNull());

            var request = json.createObjectNode()
                    .put("name", "来源")
                    .put("undergraduateSchoolId", id)
                    .put("mastersSchoolId", id)
                    .put("mastersSchool", "应使用目录名称");
            mvc.perform(put("/relationships/persons/source")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(request.toString()))
                    .andExpect(status().isOk());
            roster = readData(mvc.perform(get(universityUrl)).andExpect(status().isOk()));
            assertEquals(1, roster.path("people").size());
            assertEquals(2, roster.at("/people/0/stages").size());
            assertEquals("本科", roster.at("/people/0/stages/0").asString());
            assertEquals("硕士", roster.at("/people/0/stages/1").asString());

            request.remove(List.of("undergraduateSchoolId", "mastersSchoolId", "mastersSchool"));
            mvc.perform(put("/relationships/persons/source")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(request.toString()))
                    .andExpect(status().isOk());
            person = readData(mvc.perform(get("/relationships/persons/source")).andExpect(status().isOk()));
            assertEquals(id, person.path("mastersSchoolId").asString());
            assertEquals(id, person.path("undergraduateSchoolId").asString());

            mvc.perform(put("/relationships/persons/source")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"undergraduateSchoolId\":null}"))
                    .andExpect(status().isOk());
            person = readData(mvc.perform(get("/relationships/persons/source")).andExpect(status().isOk()));
            assertEquals("来源", person.path("name").asString());
            assertEquals(id, person.path("mastersSchoolId").asString());
            assertTrue(person.path("undergraduateSchool").isNull());

            mvc.perform(put("/relationships/persons/source")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"mastersSchool\":null}"))
                    .andExpect(status().isOk());
            assertEquals(
                    0,
                    readData(mvc.perform(get(universityUrl)).andExpect(status().isOk()))
                            .path("people")
                            .size());
            person = readData(mvc.perform(get("/relationships/persons/source")).andExpect(status().isOk()));
            assertTrue(person.path("mastersSchool").isNull());
            assertTrue(person.path("undergraduateSchoolId").isNull());

            when(universities.selectList(any())).thenReturn(List.of(university));
            request.put("doctoralSchool", "模拟大学");
            mvc.perform(put("/relationships/persons/source")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(request.toString()))
                    .andExpect(status().isOk());
            university.setName("模拟大学新校名");
            person = readData(mvc.perform(get("/relationships/persons/source")).andExpect(status().isOk()));
            assertEquals(id, person.path("doctoralSchoolId").asString());
            assertEquals("模拟大学新校名", person.path("doctoralSchool").asString());

            mvc.perform(delete("/relationships/persons/source")).andExpect(status().isOk());
            assertEquals(
                    0,
                    readData(mvc.perform(get(universityUrl)).andExpect(status().isOk()))
                            .path("people")
                            .size());
        }
    }

    @Test
    void 公司经历可多次任职且支持日期校验保留和清空() throws Exception {
        String migration = Files.readString(Path.of("neo4j/migrations/V20261201_02__add_person_companies.cypher"));
        try (var session = driver.session()) {
            assertEquals(3, session.run(migration).single().get("initialized").asInt());
        }

        try (var auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsString).thenReturn("1");
            var original =
                    readData(mvc.perform(get("/relationships/persons/source")).andExpect(status().isOk()));
            assertEquals(json.createArrayNode(), original.path("companies"));

            var created = readData(mvc.perform(post("/relationships/persons")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                            {"name":"测试人物","companies":[
                              {"name":" 示例公司 ","startDate":"2020-02-29","endDate":"2022-06-30","ongoing":false},
                              {"name":"示例公司","startDate":"2025-01-01","ongoing":false},
                              {"name":"现公司","startDate":"2025-01-01","ongoing":true},
                              {"name":"另一家公司","ongoing":true}
                            ]}
                            """))
                    .andExpect(status().isOk()));
            String id = created.path("id").asString();
            assertFalse(id.isBlank());
            String url = "/relationships/persons/" + id;
            var saved =
                    readData(mvc.perform(get(url)).andExpect(status().isOk())).path("companies");
            assertEquals(4, saved.size());
            assertEquals("示例公司", saved.at("/0/name").asString());
            assertEquals("2020-02-29", saved.at("/0/startDate").asString());
            assertEquals("2022-06-30", saved.at("/0/endDate").asString());
            assertEquals("示例公司", saved.at("/1/name").asString());
            assertTrue(saved.at("/1/endDate").isNull());
            assertEquals(false, saved.at("/1/ongoing").booleanValue());
            assertEquals(saved.at("/1/startDate"), saved.at("/2/startDate"));
            assertEquals(saved.at("/1/endDate"), saved.at("/2/endDate"));
            assertTrue(saved.at("/2/ongoing").booleanValue());
            assertTrue(saved.at("/3/startDate").isNull());
            assertTrue(saved.at("/3/ongoing").booleanValue());

            try (var session = driver.session()) {
                assertEquals(
                        0, session.run(migration).single().get("initialized").asInt());
            }

            for (String invalid : List.of(
                    "null",
                    "[null]",
                    "[{\"name\":\" \",\"ongoing\":false}]",
                    "[{\"name\":\"示例公司\"}]",
                    "[{\"name\":\"示例公司\",\"endDate\":\"2025-02-01\",\"ongoing\":true}]",
                    "[{\"name\":\"示例公司\",\"startDate\":\"2025-02-29\",\"ongoing\":false}]",
                    "[{\"name\":\"示例公司\",\"startDate\":\"2025-1-01\",\"ongoing\":false}]",
                    "[{\"name\":\"示例公司\",\"startDate\":\"2025-02-02\",\"endDate\":\"2025-02-01\",\"ongoing\":false}]")) {
                mvc.perform(put(url).contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\"测试人物\",\"companies\":" + invalid + "}"))
                        .andExpect(status().isBadRequest());
            }
            mvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content("""
                    {"name":"修改后的姓名"}
                    """))
                    .andExpect(status().isOk());
            assertEquals(
                    saved,
                    readData(mvc.perform(get(url)).andExpect(status().isOk())).path("companies"));

            var exports = new RelationshipDatasets(graphContext.getBeanProvider(Driver.class), true);
            var exported = exports.datasets().getFirst().readBatch(1L, "", 10).stream()
                    .filter(row -> id.equals(row.get("id")))
                    .findFirst()
                    .orElseThrow();
            var stored = json.readTree((String) exported.get("companies"));
            assertEquals("示例公司", stored.at("/0/name").asString());
            assertEquals(json.booleanNode(false), stored.at("/1/ongoing"));
            assertEquals(json.booleanNode(true), stored.at("/2/ongoing"));

            mvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content("""
                    {"name":"修改后的姓名","companies":[]}
                    """))
                    .andExpect(status().isOk());
            assertEquals(
                    json.createArrayNode(),
                    readData(mvc.perform(get(url)).andExpect(status().isOk())).path("companies"));
        }
    }

    @Test
    void testExport_人物档案按人分页合并双向关联并排除跨用户关系() throws Exception {
        try (var session = driver.session()) {
            session.run("""
                    MATCH (a:Person {id:'source'}), (b:Person {id:'target'}), (c:Person {id:'foreign'})
                    CREATE (a)-[:RELATES_TO {userId:1,relationType:'同学',direction:'双向',description:'小学'}]->(b),
                           (b)-[:RELATES_TO {userId:1,relationType:'老师',direction:'单向'}]->(a),
                           (a)-[:RELATES_TO {userId:2,relationType:'越权'}]->(b),
                           (a)-[:RELATES_TO {userId:1,relationType:'越权'}]->(c),
                           (:Person {id:'unlinked',userId:1,name:'无关联'})
                    """).consume();
        }
        var exports = new RelationshipDatasets(graphContext.getBeanProvider(Driver.class), true);
        assertEquals(1, exports.datasets().size());
        var people = exports.datasets().getFirst();
        String cursor = null;
        for (String expected : List.of("source", "target", "unlinked")) {
            var batch = people.readBatch(1L, cursor, 1);
            assertEquals(1, batch.size());
            var row = batch.getFirst();
            assertEquals(expected, row.get("id"));
            cursor = expected;
            if (expected.equals("unlinked")) {
                assertNull(row.get("relationships"));
                continue;
            }
            var details = json.readTree((String) row.get("relationshipDetails"));
            assertEquals(2, details.size());
            assertTrue(details.toString().contains("小学"));
            assertFalse(details.toString().contains("越权"));
            String summary = (String) row.get("relationships");
            assertTrue(summary.contains("同学"));
            assertTrue(summary.contains("老师"));
        }
        assertTrue(people.readBatch(1L, cursor, 1).isEmpty());
    }

    private JsonNode readData(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString())
                .path("data");
    }

    @Test
    void 强制单向关系在创建局部更新和图谱详情中方向一致() {
        var persons = graphContext.getBean(IPersonService.class);
        var relation = new RelatesToRelationship();
        relation.setRelationType("母亲");
        relation.setDirection("双向");
        var created = relationships.createRelationship(relation, 1L, "source", "target");
        assertEquals("单向", created.getDirection());
        try (var session = driver.session()) {
            assertEquals(
                    "单向",
                    session.run("MATCH ()-[r:RELATES_TO]->() RETURN r.direction AS dir")
                            .single()
                            .get("dir")
                            .asString());
            session.run("CREATE (:Person {id:'other', userId:1, name:'独立人物'})").consume();
            session.run("MATCH ()-[r:RELATES_TO]->() SET r.direction = '双向'").consume();
        }
        var graph = persons.getGraphData(1L);
        var edges = (List<?>) graph.get("edges");
        assertEquals(1, edges.size());
        var edge = (Map<?, ?>) edges.getFirst();
        assertEquals("source", edge.get("source"));
        assertEquals("target", edge.get("target"));
        assertEquals("单向", edge.get("direction"));
        for (String id : List.of("source", "target")) {
            var detail = persons.getPersonWithRelationships(1L, id)
                    .getRelationships()
                    .getFirst();
            assertEquals("单向", detail.getDirection());
            assertEquals(
                    id.equals("source") ? "target" : "source",
                    detail.getTarget().getId());
        }
        assertTrue(persons.getPersonWithRelationships(1L, "other")
                .getRelationships()
                .isEmpty());
        var patch = new RelationshipUpdateReq();
        patch.setDirection("双向");
        assertEquals(
                "单向",
                relationships.updateRelationship(1L, created.getId(), patch).getDirection());
        var friend = new RelationshipUpdateReq();
        friend.setRelationType("朋友");
        friend.setDirection("双向");
        assertEquals(
                "双向",
                relationships.updateRelationship(1L, created.getId(), friend).getDirection());
        var teacher = new RelationshipUpdateReq();
        teacher.setRelationType("老师");
        assertEquals(
                "单向",
                relationships.updateRelationship(1L, created.getId(), teacher).getDirection());
    }

    @Test
    void 创建详情更新使用同一字符串标识且更新只影响指定关系() throws Exception {
        try (var auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(1L);
            auth.when(StpUtil::getLoginIdAsString).thenReturn("1");
            var created = mvc.perform(
                            post("/relationships")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(
                                            "{\"sourcePersonId\":\"source\",\"targetPersonId\":\"target\",\"relationType\":\"朋友\"}"))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            var response = json.readTree(created);
            assertEquals(0, response.path("code").asInt());
            assertTrue(response.at("/data/id").isString());
            String id = response.at("/data/id").asString();
            assertFalse(id.isBlank());
            try (var session = driver.session()) {
                String stored = session.run("MATCH ()-[r:RELATES_TO]->() RETURN elementId(r) AS id")
                        .single()
                        .get("id")
                        .asString();
                assertEquals(stored, id);
            }

            var detail = mvc.perform(get("/relationships/persons/source"))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            assertEquals(
                    id, json.readTree(detail).at("/data/relationships/0/id").asString());
            var other = new RelatesToRelationship();
            other.setRelationType("同事");
            String otherId = relationships
                    .createRelationship(other, 1L, "source", "target")
                    .getId();
            assertNotEquals(id, otherId);

            var updated = mvc.perform(put("/relationships/{id}", id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"relationType\":\"家人\",\"description\":\"更新\"}"))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            assertEquals(id, json.readTree(updated).at("/data/id").asString());
            var patch = new RelationshipUpdateReq();
            patch.setTags("标签");
            var patched = relationships.updateRelationship(1L, id, patch);
            assertEquals("家人", patched.getRelationType());
            assertEquals("更新", patched.getDescription());
            var cleared = readData(mvc.perform(put("/relationships/{id}", id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"description\":null}"))
                    .andExpect(status().isOk()));
            assertTrue(cleared.path("description").isNull());
            assertEquals("标签", cleared.path("tags").asString());
            mvc.perform(put("/relationships/{id}", id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"direction\":null}"))
                    .andExpect(status().isBadRequest());
            try (var session = driver.session()) {
                assertEquals(
                        "家人",
                        session.run(
                                        "MATCH ()-[r:RELATES_TO]->() WHERE elementId(r)=$id RETURN r.relationType AS type",
                                        Map.of("id", id))
                                .single()
                                .get("type")
                                .asString());
                assertEquals(
                        "同事",
                        session.run(
                                        "MATCH ()-[r:RELATES_TO]->() WHERE elementId(r)=$id RETURN r.relationType AS type",
                                        Map.of("id", otherId))
                                .single()
                                .get("type")
                                .asString());
                assertThrows(IllegalArgumentException.class, () -> relationships.deleteRelationship(2L, id));
                mvc.perform(delete("/relationships/{id}", id)).andExpect(status().isOk());
                assertEquals(
                        otherId,
                        session.run("MATCH ()-[r:RELATES_TO]->() RETURN elementId(r) AS id")
                                .single()
                                .get("id")
                                .asString());
            }
        }
    }

    @Test
    void 跨用户和不存在的关系标识不能更新且已有关系直接可用() {
        String id;
        try (var session = driver.session()) {
            id = session.run("MATCH (a:Person {id:'source'}), (b:Person {id:'target'}) "
                            + "CREATE (a)-[r:RELATES_TO {relationType:'原有关系'}]->(b) RETURN elementId(r) AS id")
                    .single()
                    .get("id")
                    .asString();
        }
        var update = new RelationshipUpdateReq();
        update.setRelationType("更新");
        assertThrows(RuntimeException.class, () -> relationships.updateRelationship(2L, id, update));
        assertThrows(RuntimeException.class, () -> relationships.updateRelationship(1L, "missing", update));
        assertEquals(id, relationships.updateRelationship(1L, id, update).getId());
    }
}
