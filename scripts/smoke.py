#!/usr/bin/env python3
"""Real local acceptance; optional outages restore only this demo's services."""
import argparse
import base64
import copy
import datetime as dt
import hashlib
import hmac
import http.client
import json
import os
from pathlib import Path
import subprocess
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid

ROOT = Path(__file__).resolve().parent.parent
SECRET = os.environ.get('SIGNING_SECRET', 'fictional-local-hmac-secret-at-least-32-characters')
CUSTOMER = '11111111-1111-4111-8111-111111111111'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base-url', default=os.environ.get('BASE_URL', 'http://localhost:3002'))
    parser.add_argument('--compose-project', default='payment-webhook-processor')
    parser.add_argument('--outages', action='store_true')
    args = parser.parse_args()
    base = args.base_url.rstrip('/')
    credential = base64.b64encode(('operator:' + os.environ.get('DEMO_PASSWORD', 'DemoEvents2026!')).encode()).decode()

    def request(method, path, value=None, raw=None, auth=True, headers=None):
        body = raw if raw is not None else (None if value is None else json.dumps(value).encode())
        combined = {'Content-Type': 'application/json', 'Origin': base}
        if auth:
            combined['Authorization'] = 'Basic ' + credential
        combined.update(headers or {})
        req = urllib.request.Request(base + path, data=body, method=method, headers=combined)
        try:
            result = urllib.request.urlopen(req, timeout=10)
        except urllib.error.HTTPError as error:
            result = error
        with result:
            data = result.read().decode()
            try:
                data = json.loads(data)
            except ValueError:
                pass
            return result.status, data

    def snapshot():
        status, data = request('GET', '/api/snapshot')
        assert status == 200, ('snapshot', status)
        return data

    def row(data, group, event_id):
        return next((r for r in data[group] if r.get('event_id') == event_id), None)

    def wait(predicate, timeout=25):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            result = predicate()
            if result:
                return result
            time.sleep(.15)
        raise AssertionError('Timed out waiting for the persisted acceptance condition')

    def event(subscription, revision, state):
        return {'eventId': str(uuid.uuid4()), 'customerId': CUSTOMER, 'subscriptionId': subscription,
                'revision': revision, 'state': state, 'occurredAt': dt.datetime.now(dt.timezone.utc).isoformat()}

    def send(raw, stamp=None):
        stamp = stamp or str(int(time.time()))
        signed = hmac.new(SECRET.encode(), stamp.encode() + b'.' + raw, hashlib.sha256).hexdigest()
        return request('POST', '/webhooks/demo-pay', raw=raw, auth=False,
                       headers={'X-Event-Timestamp': stamp, 'X-Event-Signature': signed})

    def encoded(value):
        return json.dumps(value, separators=(',', ':')).encode()

    def wait_state(group, event_id, field, expected):
        return wait(lambda: (r if r and r[field] == expected else None) if (r := row(snapshot(), group, event_id)) else None)

    def service(action, name):
        subprocess.run(['docker', 'compose', '-p', args.compose_project, action, name], cwd=ROOT, check=True, stdout=subprocess.DEVNULL)

    assert request('GET', '/health/live', auth=False)[0] == 200
    assert request('GET', '/api/snapshot', auth=False)[0] == 401
    for path in ['/api/outbox/' + str(uuid.uuid4()) + '/retry', '/%61pi/outbox/' + str(uuid.uuid4()) + '/retry']:
        assert request('POST', path, {}, headers={'Origin': 'https://untrusted.example.org'})[0] == 403
    assert request('POST', '/webhooks/demo-pay', raw=b'{}', auth=False)[0] == 401
    assert send(b'{}')[0] == 400
    assert send(b'null')[0] == 400
    url = urllib.parse.urlparse(base)
    connection = http.client.HTTPConnection(url.hostname, url.port, timeout=10)
    try:
        connection.request('POST', '/webhooks/demo-pay', body=iter([b'x' * 65537]), headers={'Content-Type': 'application/json'}, encode_chunked=True)
        assert connection.getresponse().status == 413
    finally:
        connection.close()

    status, created = request('POST', '/api/demo/scenarios/normal', {})
    assert status == 200
    subscription = created['subscriptionId']
    wait_state('deliveries', created['eventId'], 'outcome', 'APPLIED')
    first = event(subscription, 2, 'PAST_DUE')
    raw = encoded(first)
    assert send(raw, str(int(time.time()) - 301))[0] == 401
    for invalid in [dict(first, revision=2.8), dict(first, revision="2"), dict(first, state=1)]:
        assert send(encoded(invalid))[0] == 400
    assert send(raw + b' {}')[0] == 400
    assert send(raw.decode().encode('utf-16'))[0] == 400
    assert send(raw)[0] == 202
    assert send(raw)[0] == 200
    altered = copy.deepcopy(first)
    altered['revision'] = 3
    assert send(encoded(altered))[0] == 409
    wait_state('inbox', first['eventId'], 'status', 'APPLIED')
    wait_state('deliveries', first['eventId'], 'outcome', 'APPLIED')
    for revision, state, expected in [(1, 'ACTIVE', 'OBSOLETE'), (2, 'CANCELED', 'CONFLICT'), (3, 'CANCELED', 'APPLIED'), (4, 'ACTIVE', 'CONFLICT')]:
        value = event(subscription, revision, state)
        assert send(encoded(value))[0] == 202
        wait_state('inbox', value['eventId'], 'status', expected)
        if expected == 'APPLIED':
            wait_state('deliveries', value['eventId'], 'outcome', 'APPLIED')
        else:
            assert row(snapshot(), 'outbox', value['eventId']) is None
    forbidden = event(subscription, 4, 'CANCELED')
    forbidden['customerId'] = str(uuid.uuid4())
    assert send(encoded(forbidden))[0] == 404
    details = snapshot()
    assert len([r for r in details['deliveries'] if r['event_id'] == first['eventId']]) == 1
    assert SECRET not in json.dumps(details)
    report = {'http_acceptance': True, 'raw_hmac_and_chunked_limit': True, 'strict_json_and_utf8': True, 'persisted_idempotency': True,
              'revision_rules': True, 'origin_guard_including_encoded_path': True, 'consumer_effect_deduplication': True}

    if args.outages:
        interrupted = event(subscription, 4, 'CANCELED')
        try:
            service('stop', 'rabbitmq')
            assert request('GET', '/health/live', auth=False)[0] == 200
            assert send(encoded(interrupted))[0] == 202
            wait_state('inbox', interrupted['eventId'], 'status', 'APPLIED')
            assert row(snapshot(), 'outbox', interrupted['eventId'])['status'] != 'SENT'
            assert row(snapshot(), 'deliveries', interrupted['eventId']) is None
        finally:
            service('start', 'rabbitmq')
        retried = False

        def recovered():
            nonlocal retried
            data = snapshot()
            current = row(data, 'outbox', interrupted['eventId'])
            if current['status'] == 'DEAD' and not retried:
                assert request('POST', '/api/outbox/' + interrupted['eventId'] + '/retry', {})[0] == 200
                retried = True
            return current['status'] == 'SENT' and row(data, 'deliveries', interrupted['eventId']) is not None

        wait(recovered, 90)
        report.update({'broker_outage_persisted_without_false_delivery': True, 'broker_recovered': True, 'manual_replay_needed': retried})
        pending = event(subscription, 5, 'CANCELED')
        try:
            service('stop', 'postgres')
            assert request('GET', '/health/live', auth=False)[0] == 503
            assert send(encoded(pending))[0] == 503
        finally:
            service('start', 'postgres')
        wait(lambda: request('GET', '/health/live', auth=False)[0] == 200, 60)
        assert row(snapshot(), 'inbox', pending['eventId']) is None
        assert send(encoded(pending))[0] == 202
        wait_state('deliveries', pending['eventId'], 'outcome', 'APPLIED')
        report.update({'database_outage_never_acknowledged_unpersisted_event': True, 'database_recovered': True})
    print(json.dumps(report, indent=2))


if __name__ == '__main__':
    main()
