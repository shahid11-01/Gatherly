// Gatherly load test (Node 18+, no dependencies). Same mix as gatherly.k6.js, for machines without k6.
//
//   node loadtest/run.mjs --base http://localhost:9699 --vus 100 --duration 60 --users 200
//
// ONLY run this against a backend that uses the separate gatherly_test schema (see loadtest/README.md).
// It signs up throw-away users (lt-<n>@loadtest.local), creates events and sends join requests.

const args = Object.fromEntries(
    process.argv.slice(2).reduce((pairs, value, i, all) => {
        if (value.startsWith("--")) pairs.push([value.slice(2), all[i + 1]]);
        return pairs;
    }, []),
);
const BASE = args.base ?? "http://localhost:9699";
const VUS = Number(args.vus ?? 100);
const DURATION_S = Number(args.duration ?? 60);
const USERS = Number(args.users ?? 200);
const HOSTS = Number(args.hosts ?? 20);
const EVENTS_PER_HOST = Number(args.events ?? 3);
const PASSWORD = "LoadTest-only-1!";
const THINK_MS = [50, 250];

if (!/localhost|127\.0\.0\.1/.test(BASE)) {
    console.error("Refusing to run against a non-local backend:", BASE);
    process.exit(1);
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const rand = (min, max) => Math.floor(min + Math.random() * (max - min + 1));
const pick = (list) => list[Math.floor(Math.random() * list.length)];

async function call(method, path, { token, body } = {}) {
    const headers = { "Content-Type": "application/json" };
    if (token) headers.Authorization = `Bearer ${token}`;
    const started = performance.now();
    try {
        const res = await fetch(BASE + path, { method, headers, body: body ? JSON.stringify(body) : undefined });
        const text = await res.text();
        return { status: res.status, text, ms: performance.now() - started };
    } catch (e) {
        return { status: 0, text: String(e), ms: performance.now() - started };
    }
}

async function pool(items, concurrency, fn) {
    const results = [];
    let next = 0;
    await Promise.all(Array.from({ length: concurrency }, async () => {
        while (next < items.length) {
            const i = next++;
            results[i] = await fn(items[i], i);
        }
    }));
    return results;
}

// ---------- setup (not measured) ----------
async function setup() {
    const emails = Array.from({ length: USERS }, (_, i) => `lt-${i}@loadtest.local`);
    await pool(emails, 20, (email, i) => call("POST", "/api/auth/signup", {
        body: { userName: `Load ${i}`, email, password: PASSWORD, userPhone: null },
    }));
    const tokens = await pool(emails, 20, async (email) => {
        const res = await call("POST", "/api/auth/signin", { body: { email, password: PASSWORD } });
        if (res.status !== 200) throw new Error(`login failed for ${email}: ${res.status} ${res.text.slice(0, 200)}`);
        return JSON.parse(res.text).accessToken;
    });

    const categories = ["MUSIC", "SPORTS", "OUTDOOR", "TECH", "FOOD_AND_DRINK", "ARTS", "GAMING", "COOKING", "EDUCATION", "OTHER"];
    const start = new Date(Date.now() + 7 * 864e5);
    const end = new Date(start.getTime() + 3 * 36e5);
    const iso = (d) => d.toISOString().slice(0, 19);
    const jobs = [];
    for (let h = 0; h < Math.min(HOSTS, USERS); h++) {
        for (let e = 0; e < EVENTS_PER_HOST; e++) jobs.push({ h, e });
    }
    const eventIds = (await pool(jobs, 10, async ({ h, e }) => {
        const res = await call("POST", "/api/event/create", {
            token: tokens[h],
            body: {
                title: `Load event ${h}-${e}`, description: "Created by the load test",
                startDate: iso(start), endDate: iso(end), maxParticipants: rand(5, 50), category: pick(categories),
            },
        });
        return res.status === 200 ? Number(res.text) : null;
    })).filter(Boolean);
    if (eventIds.length === 0) throw new Error("no events created");
    return { tokens, eventIds };
}

// ---------- measured run ----------
const stats = new Map(); // name -> { ms: [], errors, expected4xx, statuses }
function record(name, res, expected4xx = []) {
    let s = stats.get(name);
    if (!s) stats.set(name, (s = { ms: [], errors: 0, business: 0, statuses: {} }));
    s.ms.push(res.ms);
    s.statuses[res.status] = (s.statuses[res.status] ?? 0) + 1;
    if (res.status >= 200 && res.status < 300) return;
    if (expected4xx.includes(res.status)) s.business++;
    else s.errors++;
}

const ACTIONS = [
    // weight, name, fn
    [30, "GET /api/event/eventAll/{page}", (ctx) => call("GET", `/api/event/eventAll/${rand(0, 3)}`, { token: ctx.token })],
    [10, "GET /api/event/featured/0", (ctx) => call("GET", "/api/event/featured/0", { token: ctx.token })],
    [10, "GET /api/event/nearby/0", (ctx) => call("GET", "/api/event/nearby/0", { token: ctx.token })],
    [30, "GET /api/event/{id}", (ctx) => call("GET", `/api/event/${pick(ctx.eventIds)}`, { token: ctx.token })],
    // join: 400 ALREADY_REQUESTED / HOST_CANNOT_REQUEST and 409 JOIN_EVENT_FULL are normal business answers
    [10, "POST /api/participant/join/{id}", (ctx) => call("POST", `/api/participant/join/${pick(ctx.eventIds)}`, { token: ctx.token }), [400, 409]],
    [10, "GET /api/auth/user/me", (ctx) => call("GET", "/api/auth/user/me", { token: ctx.token })],
];
const TOTAL_WEIGHT = ACTIONS.reduce((sum, a) => sum + a[0], 0);
function chooseAction() {
    let r = Math.random() * TOTAL_WEIGHT;
    for (const action of ACTIONS) {
        if ((r -= action[0]) < 0) return action;
    }
    return ACTIONS[0];
}

function percentile(sorted, p) {
    if (sorted.length === 0) return 0;
    return sorted[Math.min(sorted.length - 1, Math.ceil((p / 100) * sorted.length) - 1)];
}

async function main() {
    console.log(`setup: ${USERS} users, ${HOSTS * EVENTS_PER_HOST} events on ${BASE}`);
    const { tokens, eventIds } = await setup();
    console.log(`run: ${VUS} VUs for ${DURATION_S}s`);
    const deadline = Date.now() + DURATION_S * 1000;
    const started = performance.now();
    await Promise.all(Array.from({ length: VUS }, async (_, vu) => {
        const ctx = { token: tokens[vu % tokens.length], eventIds };
        await sleep(rand(0, 1000)); // ramp
        while (Date.now() < deadline) {
            const [, name, fn, expected] = chooseAction();
            record(name, await fn(ctx), expected);
            await sleep(rand(...THINK_MS));
        }
    }));
    const seconds = (performance.now() - started) / 1000;

    let total = 0, errors = 0;
    const all = [];
    const rows = [...stats.entries()].map(([name, s]) => {
        const sorted = [...s.ms].sort((a, b) => a - b);
        total += s.ms.length; errors += s.errors; all.push(...s.ms);
        return {
            endpoint: name, requests: s.ms.length,
            p50: +percentile(sorted, 50).toFixed(1), p95: +percentile(sorted, 95).toFixed(1),
            p99: +percentile(sorted, 99).toFixed(1), errors: s.errors, business4xx: s.business,
            statuses: JSON.stringify(s.statuses),
        };
    }).sort((a, b) => b.p95 - a.p95);
    all.sort((a, b) => a - b);
    console.table(rows);
    const summary = {
        vus: VUS, seconds: +seconds.toFixed(1), requests: total, rps: +(total / seconds).toFixed(1),
        p50: +percentile(all, 50).toFixed(1), p95: +percentile(all, 95).toFixed(1), p99: +percentile(all, 99).toFixed(1),
        errorRate: `${((errors / Math.max(total, 1)) * 100).toFixed(2)}%`,
    };
    console.log("SUMMARY", JSON.stringify(summary));
    if (args.out) {
        const { writeFileSync } = await import("node:fs");
        writeFileSync(args.out, JSON.stringify({ summary, endpoints: rows }, null, 2));
    }
}

main().catch((e) => {
    console.error(e);
    process.exit(1);
});
