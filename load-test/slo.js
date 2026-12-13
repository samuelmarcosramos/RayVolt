import http from 'k6/http';
import { check, fail } from 'k6';
import { Rate, Trend } from 'k6/metrics';

const BASE = __ENV.BASE_URL || 'http://localhost:3000';
const RATE = Number(__ENV.RATE || 10);
const DURATION = __ENV.DURATION || '5m';

const serverErrors = new Rate('server_errors');
const telemetryLag = new Trend('telemetry_lag_p95_seconds');
const telemetryLagMeasured = new Rate('telemetry_lag_measured');

export const options = {
  scenarios: {
    api: {
      executor: 'constant-arrival-rate',
      rate: RATE,
      timeUnit: '1s',
      duration: DURATION,
      preAllocatedVUs: 20,
      maxVUs: 50,
    },
  },
  thresholds: {
    'http_req_duration{slo:api}': ['p(95)<=500'],
    server_errors: ['rate<0.01'],
    'checks{slo:api}': ['rate>0.99'],
    telemetry_lag_p95_seconds: ['max<=5'],
    telemetry_lag_measured: ['rate==1'],
  },
};

const OPERATOR_REQUESTS = ['/api/scooters', '/api/scooters/state', '/api/hubs'];
const RIDER_REQUESTS = ['/api/scooters/available'];

function tryLogin(email, password) {
  const res = http.post(`${BASE}/api/auth/login`, JSON.stringify({ email, password }),
    { headers: { 'Content-Type': 'application/json' }, tags: { slo: 'setup' } });
  return res.status === 200 ? res.json('token') : null;
}

function login(email, password) {
  const token = tryLogin(email, password);
  if (token == null) {
    fail(`login as ${email} failed`);
  }
  return token;
}

function bearer(token, tags) {
  return { headers: { Authorization: `Bearer ${token}` }, tags };
}

function fixedAccount(adminToken, password, role, riderCategory) {
  const email = `k6-${role.toLowerCase()}@rayvolt.test`;
  const token = tryLogin(email, password);
  if (token != null) {
    return token;
  }
  const body = JSON.stringify({ name: `k6 ${role.toLowerCase()}`, email, password, role, riderCategory });
  const res = http.post(`${BASE}/api/users`, body, {
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${adminToken}` },
    tags: { slo: 'setup' },
  });
  if (res.status !== 201) {
    fail(`creating the ${role} account failed with ${res.status}`);
  }
  return login(email, password);
}

export function setup() {
  const email = __ENV.RAYVOLT_ADMIN_EMAIL;
  const password = __ENV.RAYVOLT_ADMIN_PASSWORD;
  if (!email || !password) {
    fail('RAYVOLT_ADMIN_EMAIL and RAYVOLT_ADMIN_PASSWORD must be set');
  }
  const admin = login(email, password);
  const accountPassword = `${password}-k6-load`;
  return {
    admin,
    operator: fixedAccount(admin, accountPassword, 'OPERATOR', null),
    rider: fixedAccount(admin, accountPassword, 'USER', 'WORKER'),
  };
}

export default function (tokens) {
  const all = OPERATOR_REQUESTS.length + RIDER_REQUESTS.length;
  const pick = __ITER % all;
  const isRider = pick >= OPERATOR_REQUESTS.length;
  const path = isRider ? RIDER_REQUESTS[pick - OPERATOR_REQUESTS.length] : OPERATOR_REQUESTS[pick];
  const token = isRider ? tokens.rider : tokens.operator;

  const res = http.get(`${BASE}${path}`, bearer(token, { slo: 'api', name: path }));
  serverErrors.add(res.status >= 500, { name: path });
  check(res, { 'status is 200': (r) => r.status === 200 }, { slo: 'api' });
}

export function teardown(tokens) {
  const res = http.get(`${BASE}/api/metrics/tech`, bearer(tokens.admin, { slo: 'setup' }));
  const lag = res.status === 200 ? res.json().find((m) => m.metric === 'TELEMETRY_LAG') : null;
  const measured = lag != null && lag.current != null;
  telemetryLagMeasured.add(measured);
  if (measured) {
    telemetryLag.add(lag.current);
  }
}
