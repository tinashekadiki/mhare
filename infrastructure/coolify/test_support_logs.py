"""Author: Tinashe K"""
import json
import unittest
from support_logs import support_timeline


class SupportTimelineTest(unittest.TestCase):
    def test_follows_async_handoffs_even_when_containers_return_in_reverse_order(self):
        entries = [
            dict(event="messaging.delivery", eventId="receipt", queue="document", timestamp="4"),
            dict(event="messaging.outbox", eventId="receipt", correlationId="payment", timestamp="3"),
            dict(event="messaging.outbox", eventId="payment", correlationId="ticket", timestamp="2"),
            dict(event="http.request", correlationId="ticket", message="sensitive", **{"@timestamp":"1"}),
            dict(event="http.request", correlationId="ticket-other", timestamp="5"),
            dict(event="unrelated", correlationId="ticket", timestamp="6"),
        ]
        lines = ["not JSON", "[]", *map(json.dumps, entries)]
        result = support_timeline(lines, "ticket")
        self.assertEqual(["1", "2", "3", "4"], [row["timestamp"] for row in result])
        self.assertNotIn("sensitive", str(result))
        self.assertEqual(result, support_timeline(lines, "receipt"))
        self.assertEqual([], support_timeline(lines, "missing"))



class SupportHistoryTest(unittest.TestCase):
    def test_bounded_history_survives_replacement_and_redacts_raw_messages(self):
        from pathlib import Path
        from tempfile import TemporaryDirectory
        from support_logs import capture, history
        with TemporaryDirectory() as directory:
            root = Path(directory)
            private = dict(event="http.request", service="edge", correlationId="lookup",
                           timestamp="2026-12-29T23:33:00+00:00", message="private", cookie="secret")
            java = dict(event="http.request", service="api-gateway", correlationId="lookup",
                        **{"@timestamp": "2026-12-29T23:33:01.123456789Z"})
            lines = [json.dumps(private), json.dumps(java), "unstructured", '{"event":[]}',
                     '{"event":"http.request","timestamp":"bad"}']
            from datetime import datetime
            now = int(datetime.fromisoformat(private["timestamp"]).timestamp()) + 30
            capture(root, lines, now)
            capture(root, lines, now + 60)
            archived = list(history(root, now - 60))
            self.assertEqual(2, len(archived))
            self.assertNotIn("private", str(archived))
            self.assertNotIn("secret", str(archived))
            self.assertEqual(["edge", "api-gateway"], [event["service"] for event in
                             support_timeline(archived + lines, "lookup")])
            self.assertEqual([], list(history(root, now)))
            self.assertEqual(0o600, next(root.glob("*.jsonl")).stat().st_mode & 0o777)
            capture(root, lines, now + 86470)
            self.assertEqual([], list(root.glob("*.jsonl")))

    def test_history_caps_bytes_and_handles_overlapping_deployments(self):
        from pathlib import Path
        from tempfile import TemporaryDirectory
        from support_logs import capture, history
        with TemporaryDirectory() as directory:
            root = Path(directory)
            def record(minute, key):
                return json.dumps(dict(event="http.request", timestamp=f"1970-01-01T00:0{minute}:01Z",
                                       correlationId=key))
            capture(root, [record(1,"first")], 62)
            capture(root, [record(1,"second")], 122)
            self.assertEqual(2, len(list(history(root, 0))))
            capture(root, [record(2,"third")], 125, limit=150)
            self.assertLessEqual(sum(p.stat().st_size for p in root.glob("*.jsonl")), 150)
            self.assertEqual(["third"], [json.loads(line)["correlationId"] for line in history(root, 0)])


if __name__ == "__main__":
    unittest.main()
