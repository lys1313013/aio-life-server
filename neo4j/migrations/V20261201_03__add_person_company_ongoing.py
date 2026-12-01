#!/usr/bin/env python3
"""为人物公司经历写入独立的至今状态。"""

import json
import os

from neo4j import GraphDatabase


def migrate(tx):
    records = list(tx.run("""
        MATCH (p:Person)
        WHERE p.companies IS NOT NULL AND p.companies <> '[]'
        RETURN elementId(p) AS id, p.companies AS companies
        """))
    updates = []
    for record in records:
        companies = json.loads(record["companies"])
        if not isinstance(companies, list) or any(not isinstance(item, dict) for item in companies):
            raise ValueError(f"人物节点 {record['id']} 的公司经历必须是对象数组")
        changed = False
        for company in companies:
            if "ongoing" in company:
                if not isinstance(company["ongoing"], bool):
                    raise ValueError(f"人物节点 {record['id']} 的至今状态必须是布尔值")
                continue
            # 旧界面将有开始日期且无结束日期的记录显示为至今。
            company["ongoing"] = bool(company.get("startDate") and not company.get("endDate"))
            changed = True
        if changed:
            updates.append({
                "id": record["id"],
                "original": record["companies"],
                "companies": json.dumps(companies, ensure_ascii=False, separators=(",", ":")),
            })

    updated = tx.run("""
        UNWIND $updates AS row
        MATCH (p:Person)
        WHERE elementId(p) = row.id AND p.companies = row.original
        SET p.companies = row.companies
        RETURN count(p) AS updated
        """, updates=updates).single()["updated"]
    if updated != len(updates):
        raise RuntimeError("迁移期间公司经历发生变化，已回滚本次迁移")
    return updated


def main():
    with GraphDatabase.driver(
        os.environ["NEO4J_URI"],
        auth=(os.environ["NEO4J_USERNAME"], os.environ["NEO4J_PASSWORD"]),
    ) as driver:
        with driver.session(database=os.environ["NEO4J_DATABASE"]) as session:
            print(f"updated={session.execute_write(migrate)}")


if __name__ == "__main__":
    main()
