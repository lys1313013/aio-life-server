CREATE CONSTRAINT university_id_unique IF NOT EXISTS
FOR (school:University) REQUIRE school.id IS UNIQUE;

MATCH (person:Person)
UNWIND [
  {stage: 'UNDERGRADUATE', name: person.undergraduateSchool},
  {stage: 'MASTERS', name: person.mastersSchool},
  {stage: 'DOCTORAL', name: person.doctoralSchool}
] AS study
WITH person, study, trim(study.name) AS name
WHERE name <> '' AND NOT EXISTS {
  MATCH (person)-[:STUDIED_AT {stage: study.stage}]->(:University)
}
WITH person, study, head([entry IN $catalog WHERE entry[0] = name | entry[1]]) AS schoolId
FOREACH (id IN CASE WHEN schoolId IS NULL THEN [] ELSE [schoolId] END |
  MERGE (school:University {id: id})
  MERGE (person)-[:STUDIED_AT {stage: study.stage}]->(school)
)
RETURN count(schoolId) AS linked, count(*) - count(schoolId) AS unmatched;
