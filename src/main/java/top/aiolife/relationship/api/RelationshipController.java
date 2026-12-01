package top.aiolife.relationship.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.relationship.convertor.RelationshipApiConvertor;
import top.aiolife.relationship.enums.UniversityStage;
import top.aiolife.relationship.pojo.entity.PersonCompany;
import top.aiolife.relationship.pojo.entity.PersonRelationship;
import top.aiolife.relationship.pojo.entity.RelatesToRelationship;
import top.aiolife.relationship.pojo.req.PersonReq;
import top.aiolife.relationship.pojo.req.RelationshipReq;
import top.aiolife.relationship.pojo.req.RelationshipUpdateReq;
import top.aiolife.relationship.pojo.vo.*;
import top.aiolife.relationship.service.IPersonService;
import top.aiolife.relationship.service.IRelationshipService;
import top.aiolife.relationship.service.impl.UniversityService;

/**
 * 关系图谱控制器。
 *
 * @author Lys
 * @date 2026/11/13
 */
@Tag(name = "人际关系")
@RestController
@RequestMapping("/relationships")
@ConditionalOnProperty(name = "aio.life.neo4j.enabled", havingValue = "true", matchIfMissing = false)
@RequiredArgsConstructor
public class RelationshipController {

    private final IPersonService personService;
    private final IRelationshipService relationshipService;
    private final UniversityService universityService;

    @Operation(summary = "搜索高校目录", description = "按学校名称搜索，最多返回 20 个选项")
    @GetMapping("/universities/search")
    public ApiResponse<List<UniversityOptionVO>> searchUniversities(@RequestParam String keyword) {
        return ApiResponse.success(universityService.search(keyword));
    }

    @Operation(summary = "查询高校及关联人物", description = "只返回当前用户的关联人物")
    @GetMapping("/universities/{id}")
    public ApiResponse<UniversityDetailVO> getUniversity(@CurrentUserId String userId, @PathVariable String id) {
        return ApiResponse.success(universityService.getDetail(IdCodec.decode(userId), id));
    }

    @Operation(summary = "查询人际关系图谱")
    @GetMapping("/graph")
    public ApiResponse<GraphVO> getGraphData(@CurrentUserId String userId) {
        return ApiResponse.success(RelationshipApiConvertor.INSTANCE.toGraphVO(
                personService.getGraphData(IdCodec.decode(userId))));
    }

    @Operation(summary = "查询人际关系人物")
    @GetMapping("/persons")
    public ApiResponse<GraphVO> getAllPersons(@CurrentUserId String userId) {
        return ApiResponse.success(RelationshipApiConvertor.INSTANCE.toGraphVO(
                personService.getGraphData(IdCodec.decode(userId))));
    }

    @Operation(summary = "查询人物详情")
    @GetMapping("/persons/{id}")
    public ApiResponse<PersonDetailVO> getPerson(@CurrentUserId String userId, @PathVariable String id) {
        return ApiResponse.success(RelationshipApiConvertor.INSTANCE.toPersonDetailVO(
                personService.getPersonWithRelationships(IdCodec.decode(userId), id)));
    }

    @Operation(summary = "搜索人际关系人物")
    @GetMapping("/persons/search")
    public ApiResponse<List<PersonVO>> searchPersons(@CurrentUserId String userId,
                                                     @RequestParam String keyword) {
        return ApiResponse.success(RelationshipApiConvertor.INSTANCE.toPersonVOList(
                personService.searchPersons(IdCodec.decode(userId), keyword)));
    }

    @Operation(summary = "新增人际关系人物")
    @PostMapping("/persons")
    public ApiResponse<PersonVO> createPerson(@CurrentUserId String userId,
                                              @Valid @RequestBody PersonReq req) {
        PersonRelationship person = toPerson(req);
        person.setUserId(IdCodec.decode(userId));
        return ApiResponse.success(RelationshipApiConvertor.INSTANCE.toPersonVO(
                personService.createPerson(person, toUniversityIds(req), toCompanies(req))));
    }

    @Operation(summary = "更新人际关系人物")
    @PutMapping("/persons/{id}")
    public ApiResponse<PersonVO> updatePerson(@CurrentUserId String userId, @PathVariable String id,
                                              @Valid @RequestBody PersonReq req) {
        PersonRelationship person = toPerson(req);
        person.setId(id);
        person.setUserId(IdCodec.decode(userId));
        return ApiResponse.success(RelationshipApiConvertor.INSTANCE.toPersonVO(
                personService.updatePerson(IdCodec.decode(userId), person, toUniversityIds(req),
                        req.isCompaniesProvided() ? toCompanies(req) : null)));
    }

    @Operation(summary = "删除人际关系人物")
    @DeleteMapping("/persons/{id}")
    public ApiResponse<Void> deletePerson(@CurrentUserId String userId, @PathVariable String id) {
        personService.deletePerson(IdCodec.decode(userId), id);
        return ApiResponse.success();
    }

    @Operation(summary = "新增人物关系")
    @PostMapping
    public ApiResponse<RelationshipVO> createRelationship(@CurrentUserId String userId,
                                                          @Valid @RequestBody RelationshipReq req) {
        RelatesToRelationship relationship = toRelationship(req.getRelationType(), req.getDirection(),
                req.getDescription(), req.getTags());
        return ApiResponse.success(RelationshipApiConvertor.INSTANCE.toRelationshipVO(
                relationshipService.createRelationship(relationship, IdCodec.decode(userId),
                        req.getSourcePersonId(), req.getTargetPersonId())));
    }

    @Operation(summary = "更新人物关系")
    @PutMapping("/{id}")
    public ApiResponse<RelationshipVO> updateRelationship(@CurrentUserId String userId, @PathVariable String id,
                                                          @Valid @RequestBody RelationshipUpdateReq req) {
        RelatesToRelationship relationship = toRelationship(req.getRelationType(), req.getDirection(),
                req.getDescription(), req.getTags());
        return ApiResponse.success(RelationshipApiConvertor.INSTANCE.toRelationshipVO(
                relationshipService.updateRelationship(IdCodec.decode(userId), id, relationship)));
    }

    @Operation(summary = "删除人物关系")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> deleteRelationship(@CurrentUserId String userId,
                                                @PathVariable String id) {
        relationshipService.deleteRelationship(IdCodec.decode(userId), id);
        return ApiResponse.success();
    }

    private PersonRelationship toPerson(PersonReq req) {
        PersonRelationship person = new PersonRelationship();
        person.setName(req.getName());
        person.setAvatar(req.getAvatar());
        person.setCategory(req.getCategory());
        person.setDescription(req.getDescription());
        person.setTags(req.getTags());
        person.setBirthday(req.getBirthday());
        person.setPhone(req.getPhone());
        person.setEmail(req.getEmail());
        person.setPrimarySchool(optionalSchool(req.getPrimarySchool()));
        person.setJuniorHighSchool(optionalSchool(req.getJuniorHighSchool()));
        person.setHighSchool(optionalSchool(req.getHighSchool()));
        person.setUndergraduateSchool(optionalSchool(req.getUndergraduateSchool()));
        person.setMastersSchool(optionalSchool(req.getMastersSchool()));
        person.setDoctoralSchool(optionalSchool(req.getDoctoralSchool()));
        person.setSocialLinks(req.getSocialLinks());
        person.setNotes(req.getNotes());
        return person;
    }

    private Map<UniversityStage, String> toUniversityIds(PersonReq req) {
        Map<UniversityStage, String> ids = new EnumMap<>(UniversityStage.class);
        addUniversityId(ids, UniversityStage.UNDERGRADUATE, req.getUndergraduateSchoolId());
        addUniversityId(ids, UniversityStage.MASTERS, req.getMastersSchoolId());
        addUniversityId(ids, UniversityStage.DOCTORAL, req.getDoctoralSchoolId());
        return ids;
    }

    private List<PersonCompany> toCompanies(PersonReq req) {
        return req.getCompanies().stream()
                .map(company -> new PersonCompany(
                        company.name().strip(), company.startDate(), company.endDate(), company.ongoing()))
                .toList();
    }

    private void addUniversityId(Map<UniversityStage, String> ids, UniversityStage stage, String id) {
        if (StringUtils.hasText(id)) {
            ids.put(stage, IdCodec.encode(IdCodec.decode(id)));
        }
    }

    private String optionalSchool(String value) {
        return StringUtils.hasText(value) ? value.strip() : null;
    }

    private RelatesToRelationship toRelationship(String relationType, String direction,
                                                 String description, String tags) {
        RelatesToRelationship relationship = new RelatesToRelationship();
        relationship.setRelationType(relationType);
        relationship.setDirection(direction);
        relationship.setDescription(description);
        relationship.setTags(tags);
        return relationship;
    }
}
