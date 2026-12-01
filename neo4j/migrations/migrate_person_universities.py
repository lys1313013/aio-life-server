#!/usr/bin/env python3
"""Link existing people using unique names from the target PostgreSQL catalog."""

import json
import subprocess
from pathlib import Path

MIGRATION = Path(__file__).with_name("V20261201_01__link_person_universities.cypher")
CATALOG_SQL = """
SELECT coalesce(json_agg(json_build_array(name, id::text)), '[]'::json)
FROM (
    SELECT btrim(name) AS name, min(id) AS id
    FROM university
    WHERE is_deleted = 0
    GROUP BY btrim(name)
    HAVING count(*) = 1
) AS catalog;
"""


def main():
    catalog = json.loads(subprocess.check_output(
        ["psql", "-X", "-qAt", "-v", "ON_ERROR_STOP=1", "-c", CATALOG_SQL],
        encoding="utf-8",
    ))
    if not catalog:
        raise SystemExit("高校目录为空，请先确认 PostgreSQL 高校目录迁移已执行。")
    commands = ":param catalog => " + json.dumps(catalog, ensure_ascii=False) + "\n"
    commands += MIGRATION.read_text(encoding="utf-8")
    subprocess.run(["cypher-shell", "--fail-fast", "--format", "plain"],
                   input=commands, encoding="utf-8", check=True)


if __name__ == "__main__":
    main()
