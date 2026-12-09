"""Verify stored AVIF originals and repair their PostgreSQL metadata in place."""

import argparse
from contextlib import closing
from dataclasses import dataclass
from hashlib import sha256
from io import BytesIO
import os
from urllib.parse import urlsplit

import boto3
from botocore.config import Config
from botocore.exceptions import ClientError
from PIL import Image, UnidentifiedImageError, features
import psycopg


MAX_BYTES = 10 * 1024 * 1024
MAX_PIXELS = 16_000_000


@dataclass(frozen=True)
class StoredObject:
    id: int
    key: str
    digest: str
    size: int


def avif_dimensions(data, stored):
    """Return dimensions only for a decodable AVIF matching the indexed bytes."""
    if len(data) != stored.size or sha256(data).hexdigest() != stored.digest:
        raise ValueError(f"对象 {stored.id} 的字节与索引不一致")
    try:
        with Image.open(BytesIO(data), formats=["AVIF"]) as image:
            if image.width <= 0 or image.height <= 0 or image.width * image.height > MAX_PIXELS:
                raise ValueError(f"对象 {stored.id} 的 AVIF 尺寸超出本工具的解码限制")
            image.load()
            return image.size
    except UnidentifiedImageError:
        return None


def candidates(connection, bucket):
    return [
        StoredObject(*row)
        for row in connection.execute(
            """
            SELECT s.id, s.object_key, s.content_hash, s.file_size
            FROM storage_object s
            WHERE s.bucket = %s AND s.is_deleted = 0
              AND s.content_type = 'application/octet-stream'
              AND s.file_size BETWEEN 1 AND %s
              AND EXISTS (
                  SELECT 1 FROM attachment a
                  WHERE a.storage_object_id = s.id AND a.is_deleted = 0
              )
            ORDER BY s.id
            """,
            (bucket, MAX_BYTES),
        )
    ]


def inspect_objects(storage, bucket, objects):
    verified = []
    missing = 0
    for stored in objects:
        try:
            response = storage.get_object(Bucket=bucket, Key=stored.key)
        except ClientError as error:
            if error.response["Error"]["Code"] not in ("NoSuchKey", "NotFound"):
                raise
            missing += 1
            continue
        with closing(response["Body"]) as body:
            if response["ContentLength"] != stored.size:
                raise ValueError(f"对象 {stored.id} 的大小与索引不一致")
            data = body.read(MAX_BYTES + 1)
        dimensions = avif_dimensions(data, stored)
        if dimensions is not None:
            verified.append((stored, dimensions))
    return verified, missing


def apply_repair(connection, bucket, verified):
    updated = 0
    with connection.transaction():
        for stored, (width, height) in verified:
            updated += connection.execute(
                """
                UPDATE storage_object s
                SET content_type = 'image/avif', image_width = %s, image_height = %s,
                    update_time = CURRENT_TIMESTAMP
                WHERE s.id = %s AND s.bucket = %s AND s.object_key = %s
                  AND s.content_hash = %s AND s.file_size = %s AND s.is_deleted = 0
                  AND s.content_type = 'application/octet-stream'
                  AND EXISTS (
                      SELECT 1 FROM attachment a
                      WHERE a.storage_object_id = s.id AND a.is_deleted = 0
                  )
                """,
                (width, height, stored.id, bucket, stored.key, stored.digest, stored.size),
            ).rowcount
    return updated


def main():
    parser = argparse.ArgumentParser(description="核验并修正已绑定 AVIF 附件的存储元数据")
    parser.add_argument("--apply", action="store_true", help="写入数据库；默认仅核验")
    args = parser.parse_args()
    if not features.check("avif"):
        parser.error("当前 Pillow 缺少 AVIF 解码支持")

    env = os.environ
    address = urlsplit("//" + env.get("AIO_LIFE_DB_URL", "127.0.0.1:5432"))
    bucket = env.get("AIO_LIFE_MINIO_BUCKET_NAME", "aiolife")
    storage = boto3.client(
        "s3",
        endpoint_url=env.get("AIO_LIFE_MINIO_ENDPOINT", "http://localhost:1300"),
        aws_access_key_id=env["AIO_LIFE_MINIO_ACCESS_KEY"],
        aws_secret_access_key=env["AIO_LIFE_MINIO_SECRET_KEY"],
        config=Config(s3={"addressing_style": "path"}, connect_timeout=10, read_timeout=30),
    )
    with psycopg.connect(
        host=address.hostname,
        port=address.port,
        dbname=env.get("AIO_LIFE_DB_NAME", "aio_life"),
        user=env["AIO_LIFE_DB_USERNAME"],
        password=env["AIO_LIFE_DB_PASSWORD"],
        sslmode=env.get("AIO_LIFE_DB_SSLMODE", "prefer"),
        options=None if args.apply else "-c default_transaction_read_only=on",
        connect_timeout=10,
        autocommit=True,
    ) as connection:
        objects = candidates(connection, bucket)
        verified, missing = inspect_objects(storage, bucket, objects)
        print(f"候选 {len(objects)}，已核验 AVIF {len(verified)}，对象缺失 {missing}")
        if args.apply:
            updated = apply_repair(connection, bucket, verified)
            print(f"已修正 {updated} 个对象的 MIME 和尺寸")


if __name__ == "__main__":
    main()
