// 为已有的人物初始化公司经历，保留已填写的记录。
MATCH (person:Person)
WHERE person.companies IS NULL
SET person.companies = '[]'
RETURN count(person) AS initialized;
