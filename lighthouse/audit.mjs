import { mkdir, readFile, writeFile } from 'node:fs/promises';
import puppeteer from 'puppeteer';
import { startFlow } from 'lighthouse';
import desktopConfig from 'lighthouse/core/config/desktop-config.js';

const BASE = process.env.BASE_URL || 'http://localhost:3000';
const MIN_SCORE = Number(process.env.MIN_SCORE || 90);
const OUT = process.env.OUT_DIR || 'reports';
const ROUTES = new URL('../frontend/src/auth/access.ts', import.meta.url);

if (!Number.isFinite(MIN_SCORE) || MIN_SCORE < 0 || MIN_SCORE > 100) {
  throw new Error(`MIN_SCORE must be a number from 0 to 100, got ${process.env.MIN_SCORE}`);
}

const config = {
  ...desktopConfig,
  settings: {
    ...desktopConfig.settings,
    onlyCategories: ['accessibility'],
    disableStorageReset: true,
    maxWaitForLoad: 15000,
  },
};

async function api(path, body, token) {
  const res = await fetch(`${BASE}${path}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: JSON.stringify(body),
  });
  if (!res.ok) {
    throw new Error(`POST ${path} failed with ${res.status}`);
  }
  return res.json();
}

async function get(path, token) {
  const res = await fetch(`${BASE}${path}`, { headers: { Authorization: `Bearer ${token}` } });
  if (!res.ok) {
    throw new Error(`GET ${path} failed with ${res.status}`);
  }
  return res.json();
}

async function seedFleetIfEmpty(operatorToken) {
  if ((await get('/api/scooters', operatorToken)).length > 0) {
    return;
  }
  const hubs = await get('/api/hubs', operatorToken);
  const types = ['Standard', 'Cargo', 'Patrol'];
  for (let i = 0; i < 8; i++) {
    await api('/api/scooters', { type: types[i % types.length], hubId: hubs[i % hubs.length].id }, operatorToken);
  }
}

async function canLogIn(email, password) {
  const res = await fetch(`${BASE}/api/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, password }),
  });
  if (res.ok) {
    return true;
  }
  if (res.status === 401) {
    return false;
  }
  throw new Error(`POST /api/auth/login failed with ${res.status}`);
}

async function fixedAccount(adminToken, role, riderCategory) {
  const email = `lighthouse-${role.toLowerCase()}@rayvolt.test`;
  const password = `${admin.password}-lighthouse`;
  if (await canLogIn(email, password)) {
    return { email, password };
  }
  const res = await fetch(`${BASE}/api/users`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${adminToken}` },
    body: JSON.stringify({ name: `Lighthouse ${role.toLowerCase()}`, email, password, role, riderCategory }),
  });
  if (res.status === 409) {
    throw new Error(`${email} exists with another password (the admin password changed). Delete that account in the database and run the audit again.`);
  }
  if (!res.ok) {
    throw new Error(`POST /api/users failed with ${res.status}`);
  }
  return { email, password };
}

async function logIn(page, account) {
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle2' });
  await page.locator('input[name="email"]').fill(account.email);
  await page.locator('input[name="password"]').fill(account.password);
  await Promise.all([
    page.waitForFunction(() => !location.pathname.startsWith('/login')),
    page.locator('button[type="submit"]').click(),
  ]);
}

async function logOut(page) {
  await page.evaluate(() => localStorage.clear());
}

async function clickButton(page, name, ready) {
  await page.locator(`::-p-aria([name="${name}"][role="button"])`).click();
  await page.waitForSelector(ready, { visible: true });
}

async function checkPage(page, path) {
  const where = await page.evaluate(() => ({
    path: location.pathname,
    denied: document.body.innerText.includes('Your role does not have access to this page.'),
  }));
  if (where.path !== path || where.denied) {
    throw new Error(`expected the page ${path}, got ${where.path}${where.denied ? ' with no access for this role' : ''}`);
  }
}

async function audit(browser, name, account, steps) {
  const page = await browser.newPage();
  const flow = await startFlow(page, { config, name });
  if (account) {
    await logIn(page, account);
  }
  for (const step of steps) {
    if (step.path) {
      await flow.navigate(`${BASE}${step.path}`, { name: step.name });
      await checkPage(page, step.path);
    } else {
      await clickButton(page, step.click, step.ready);
      await flow.snapshot({ name: step.name });
    }
  }
  await logOut(page);
  await page.close();
  const result = await flow.createFlowResult();
  await writeFile(`${OUT}/${name}.html`, await flow.generateReport());
  return result.steps.map((step) => ({
    report: name,
    step: step.name,
    score: (step.lhr.categories.accessibility.score ?? 0) * 100,
  }));
}

const admin = { email: process.env.RAYVOLT_ADMIN_EMAIL, password: process.env.RAYVOLT_ADMIN_PASSWORD };
if (!admin.email || !admin.password) {
  throw new Error('RAYVOLT_ADMIN_EMAIL and RAYVOLT_ADMIN_PASSWORD must be set');
}

const flows = [
  { name: 'logged-out', steps: [
    { path: '/login', name: 'Login' },
  ] },
  { name: 'rider', role: 'USER', riderCategory: 'WORKER', steps: [
    { path: '/', name: 'Home' },
    { path: '/availability', name: 'Find a scooter' },
    { path: '/trips', name: 'Trips' },
    { path: '/wallet', name: 'Company card' },
  ] },
  { name: 'operator', role: 'OPERATOR', steps: [
    { path: '/fleet', name: 'Fleet dashboard' },
    { click: 'Map', ready: '.site-map-leaflet', name: 'Fleet map view' },
    { path: '/hubs', name: 'Hubs' },
    { click: 'Add hub', ready: '#hub-form-title', name: 'Add hub form' },
    { path: '/revenue', name: 'Revenue' },
  ] },
  { name: 'technician', role: 'TECHNICIAN', steps: [
    { path: '/technician/tickets', name: 'Technician tickets' },
  ] },
  { name: 'client-manager', role: 'CLIENT_MANAGER', steps: [
    { path: '/rules', name: 'Rules' },
    { path: '/kpis', name: 'Business KPIs' },
    { path: '/billing', name: 'Billing' },
  ] },
  { name: 'admin', account: admin, steps: [
    { path: '/metrics', name: 'Metrics' },
    { path: '/users', name: 'Accounts' },
    { path: '/pricing', name: 'Pricing' },
  ] },
];

const routes = [...(await readFile(ROUTES, 'utf8')).matchAll(/path: '([^']+)'/g)].map((match) => match[1]);
if (routes.length === 0) {
  throw new Error(`no page paths found in ${ROUTES.pathname}`);
}
const audited = new Set(flows.flatMap((flow) => flow.steps.map((step) => step.path)));
const missing = routes.filter((path) => !audited.has(path));
if (missing.length > 0) {
  throw new Error(`pages with no accessibility audit: ${missing.join(', ')}. Add them to the flows in audit.mjs`);
}

const { token } = await api('/api/auth/login', admin);
for (const flow of flows) {
  if (flow.role) {
    flow.account = await fixedAccount(token, flow.role, flow.riderCategory ?? null);
  }
}
await seedFleetIfEmpty((await api('/api/auth/login', flows.find((flow) => flow.role === 'OPERATOR').account)).token);

await mkdir(OUT, { recursive: true });
const browser = await puppeteer.launch({ args: ['--no-sandbox'] });
const scores = [];
for (const flow of flows) {
  scores.push(...await audit(browser, flow.name, flow.account ?? null, flow.steps));
}
await browser.close();

const failed = scores.filter((s) => s.score < MIN_SCORE);
const table = ['| Report | Page or screen | Accessibility |', '|---|---|---|',
  ...scores.map((s) => `| ${s.report} | ${s.step} | ${Math.floor(s.score)}${s.score < MIN_SCORE ? ' (below ' + MIN_SCORE + ')' : ''} |`)].join('\n');
await writeFile(`${OUT}/scores.md`, `${table}\n`);
console.log(table);
if (failed.length > 0) {
  console.error(`${failed.length} page(s) below the minimum accessibility score of ${MIN_SCORE}`);
  process.exit(1);
}
