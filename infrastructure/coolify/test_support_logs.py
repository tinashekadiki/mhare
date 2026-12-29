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


if __name__ == "__main__":
    unittest.main()
