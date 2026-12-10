// Gatherly load test for k6 (https://k6.io). Same mix as run.mjs.
//
//   k6 run -e BASE=http://localhost:9699 -e VUS=100 -e USERS=200 loadtest/gatherly.k6.js
//
// ONLY run this against a backend that uses the separate gatherly_test schema (see loadtest/README.md).
import http from "k6/http";
import { check, sleep } from "k6";

const BASE = __ENV.BASE || "http://localhost:9699";
const USERS = Number(__ENV.USERS || 200);
const HOSTS = Number(__ENV.HOSTS || 20);
const EVENTS_PER_HOST = Number(__ENV.EVENTS || 3);
const PASSWORD = "LoadTest-only-1!";
const JSON_HEADERS = { "Content-Type": "application/json" };

export const options = {
    vus: Number(__ENV.VUS || 100),
    duration: __ENV.DURATION || "60s",
    setupTimeout: "10m",
    thresholds: {
        http_req_failed: ["rate<0.01"],
        http_req_duration: ["p(95)<500"],
    },
};

// join answers 400 (already requested / host) or 409 (event full) as normal business results
http.setResponseCallback(http.expectedStatuses({ min: 200, max: 299 }, 400, 409));

const auth = (token) => ({ headers: { ...JSON_HEADERS, Authorization: `Bearer ${token}` } });
const pick = (list) => list[Math.floor(Math.random() * list.length)];

export function setup() {
    if (!/localhost|127\.0\.0\.1/.test(BASE)) throw new Error(`refusing non-local backend ${BASE}`);
    const tokens = [];
    for (let i = 0; i < USERS; i++) {
        const email = `lt-${i}@loadtest.local`;
        http.post(`${BASE}/api/auth/signup`, JSON.stringify({ userName: `Load ${i}`, email, password: PASSWORD }), { headers: JSON_HEADERS });
        const res = http.post(`${BASE}/api/auth/signin`, JSON.stringify({ email, password: PASSWORD }), { headers: JSON_HEADERS });
        tokens.push(res.json("accessToken"));
    }
    const categories = ["MUSIC", "SPORTS", "OUTDOOR", "TECH", "FOOD_AND_DRINK", "ARTS", "GAMING", "COOKING", "EDUCATION", "OTHER"];
    const start = new Date(Date.now() + 7 * 864e5).toISOString().slice(0, 19);
    const end = new Date(Date.now() + 7 * 864e5 + 3 * 36e5).toISOString().slice(0, 19);
    const eventIds = [];
    for (let h = 0; h < Math.min(HOSTS, USERS); h++) {
        for (let e = 0; e < EVENTS_PER_HOST; e++) {
            const res = http.post(`${BASE}/api/event/create`, JSON.stringify({
                title: `Load event ${h}-${e}`, description: "Created by the load test", startDate: start, endDate: end,
                maxParticipants: 5 + Math.floor(Math.random() * 45), category: pick(categories),
            }), auth(tokens[h]));
            if (res.status === 200) eventIds.push(Number(res.body));
        }
    }
    return { tokens, eventIds };
}

export default function (data) {
    const token = data.tokens[(__VU - 1) % data.tokens.length];
    const r = Math.random() * 100;
    let res;
    if (r < 30) {
        res = http.get(`${BASE}/api/event/eventAll/${Math.floor(Math.random() * 4)}`, { ...auth(token), tags: { name: "eventAll" } });
    } else if (r < 40) {
        res = http.get(`${BASE}/api/event/featured/0`, { ...auth(token), tags: { name: "featured" } });
    } else if (r < 50) {
        res = http.get(`${BASE}/api/event/nearby/0`, { ...auth(token), tags: { name: "nearby" } });
    } else if (r < 80) {
        res = http.get(`${BASE}/api/event/${pick(data.eventIds)}`, { ...auth(token), tags: { name: "eventDetail" } });
    } else if (r < 90) {
        res = http.post(`${BASE}/api/participant/join/${pick(data.eventIds)}`, null, { ...auth(token), tags: { name: "join" } });
    } else {
        res = http.get(`${BASE}/api/auth/user/me`, { ...auth(token), tags: { name: "me" } });
    }
    check(res, { "no server error": (x) => x.status > 0 && x.status < 500 });
    sleep(0.05 + Math.random() * 0.2);
}
