from hashlib import sha256
from io import BytesIO
from pathlib import Path
import unittest
from unittest.mock import MagicMock, Mock

from botocore.exceptions import ClientError

from repair_avif_metadata import StoredObject, apply_repair, avif_dimensions, inspect_objects


AVIF = (Path(__file__).resolve().parents[2] / "src/test/resources/file-security/preview.avif").read_bytes()


def stored(data, id=1):
    return StoredObject(id, "objects/mock/fixture.bin", sha256(data).hexdigest(), len(data))


class RepairAvifMetadataTest(unittest.TestCase):
    def test_recognizes_original_using_bytes_instead_of_key_suffix(self):
        self.assertEqual(avif_dimensions(AVIF, stored(AVIF)), (8, 8))

    def test_ignores_markup_and_does_not_accept_truncated_avif_header(self):
        for data in (b"<html>not an image</html>", AVIF[:12]):
            with self.subTest(data=data):
                try:
                    self.assertIsNone(avif_dimensions(data, stored(data)))
                except OSError:
                    pass  # Some decoders recognize a truncated container and fail during decoding.

    def test_rejects_copy_with_same_size_and_different_hash(self):
        with self.assertRaisesRegex(ValueError, "字节与索引不一致"):
            avif_dimensions(AVIF[:-1] + bytes([AVIF[-1] ^ 1]), stored(AVIF))

    def test_missing_object_is_counted_but_access_error_aborts(self):
        storage = Mock()
        storage.get_object.side_effect = [
            ClientError({"Error": {"Code": "NoSuchKey"}}, "GetObject"),
            {"Body": BytesIO(AVIF), "ContentLength": len(AVIF)},
        ]
        existing = stored(AVIF, id=2)
        self.assertEqual(inspect_objects(storage, "fixture", [stored(AVIF), existing]),
                         ([(existing, (8, 8))], 1))
        storage.get_object.side_effect = ClientError({"Error": {"Code": "AccessDenied"}}, "GetObject")
        with self.assertRaises(ClientError):
            inspect_objects(storage, "fixture", [existing])

    def test_only_counts_rows_updated_with_the_same_indexed_identity(self):
        connection = MagicMock()
        connection.execute.side_effect = [Mock(rowcount=1), Mock(rowcount=0)]
        original = stored(AVIF)
        self.assertEqual(apply_repair(connection, "fixture", [(original, (8, 8)), (original, (8, 8))]), 1)
        connection.transaction.assert_called_once()
        sql, params = connection.execute.call_args.args
        self.assertIn("s.content_type = 'application/octet-stream'", sql)
        self.assertIn("a.storage_object_id = s.id AND a.is_deleted = 0", sql)
        self.assertEqual(params, (8, 8, original.id, "fixture", original.key, original.digest, original.size))


if __name__ == "__main__":
    unittest.main()
