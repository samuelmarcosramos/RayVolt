import json
from types import SimpleNamespace

from opentelemetry import trace
from opentelemetry.sdk.trace import TracerProvider
from opentelemetry.sdk.trace.export import SimpleSpanProcessor
from opentelemetry.sdk.trace.export.in_memory_span_exporter import InMemorySpanExporter
import pytest

from simulator import Fleet, handle_traced_command

HUBS = b'[{"id": 1, "name": "Main Gate", "lat": 40.612, "lon": -8.7175},' \
       b' {"id": 2, "name": "Production Hall", "lat": 40.606, "lon": -8.72}]'
TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736"
BACKEND_SPAN = "00f067aa0ba902b7"
EXPORTER = InMemorySpanExporter()
PROVIDER = TracerProvider()
PROVIDER.add_span_processor(SimpleSpanProcessor(EXPORTER))
trace.set_tracer_provider(PROVIDER)


class FakeClient:
    def __init__(self):
        self.published = []

    def publish(self, topic, payload, qos):
        self.published.append((topic, json.loads(payload)))


@pytest.fixture(autouse=True)
def clear_spans():
    EXPORTER.clear()


def fleet_with_scooter():
    fleet = Fleet()
    fleet.handle_hubs_message(HUBS)
    fleet.handle_fleet_message("rayvolt/fleet/7", b'{"hubId": 1}')
    return fleet


def command(body):
    return SimpleNamespace(topic="rayvolt/scooters/7/commands", payload=json.dumps(body).encode())


def reply_of(client):
    return next(message for topic, message in client.published if topic.endswith("/responses"))


def test_the_command_span_continues_the_backend_trace():
    client = FakeClient()

    handle_traced_command(client, fleet_with_scooter(), command(
        {"command": "UNLOCK", "commandId": "c-1", "traceparent": f"00-{TRACE_ID}-{BACKEND_SPAN}-01"}))

    span = EXPORTER.get_finished_spans()[0]
    assert span.name == "handle UNLOCK"
    assert format(span.context.trace_id, "032x") == TRACE_ID
    assert format(span.parent.span_id, "016x") == BACKEND_SPAN
    assert span.attributes["scooter.id"] == 7
    assert span.attributes["reply.status"] == "COMPLETED"


def test_the_reply_carries_the_simulator_span_back():
    client = FakeClient()

    handle_traced_command(client, fleet_with_scooter(), command(
        {"command": "UNLOCK", "commandId": "c-1", "traceparent": f"00-{TRACE_ID}-{BACKEND_SPAN}-01"}))

    span = EXPORTER.get_finished_spans()[0]
    assert reply_of(client)["traceparent"] == f"00-{TRACE_ID}-{format(span.context.span_id, '016x')}-01"


def test_a_rejected_command_records_the_reason():
    client = FakeClient()

    handle_traced_command(client, Fleet(), command({"command": "UNLOCK", "commandId": "c-1"}))

    span = EXPORTER.get_finished_spans()[0]
    assert span.attributes["reply.status"] == "REJECTED"
    assert span.attributes["reply.reason"] == "UNKNOWN_SCOOTER"


def test_a_command_without_a_trace_still_gets_its_reply():
    client = FakeClient()

    handle_traced_command(client, fleet_with_scooter(), command({"command": "LOCK", "commandId": "c-2"}))

    assert reply_of(client)["commandId"] == "c-2"
    assert reply_of(client)["status"] == "COMPLETED"


def test_only_the_reply_carries_the_trace():
    client = FakeClient()

    handle_traced_command(client, fleet_with_scooter(), command(
        {"command": "LOCK", "commandId": "c-3", "traceparent": f"00-{TRACE_ID}-{BACKEND_SPAN}-01"}))

    telemetry = next(message for topic, message in client.published if topic.endswith("/telemetry"))
    assert "traceparent" not in telemetry


def test_an_invalid_command_publishes_nothing():
    client = FakeClient()

    handle_traced_command(client, fleet_with_scooter(), SimpleNamespace(
        topic="rayvolt/scooters/7/commands", payload=b"not json"))

    assert client.published == []


def test_an_invalid_trace_header_is_ignored_and_the_next_command_still_works():
    client = FakeClient()
    fleet = fleet_with_scooter()

    handle_traced_command(client, fleet, command(
        {"command": "UNLOCK", "commandId": "c-4", "traceparent": 123, "tracestate": ["x"]}))
    handle_traced_command(client, fleet, command({"command": "LOCK", "commandId": "c-5"}))

    replies = [message for topic, message in client.published if topic.endswith("/responses")]
    assert [(reply["commandId"], reply["status"]) for reply in replies] == [("c-4", "COMPLETED"), ("c-5", "COMPLETED")]
