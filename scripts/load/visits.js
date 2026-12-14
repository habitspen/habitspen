// The load test's visitors, run by k6 (scripts/test_load.py starts it against
// the copy of the production stack made by scripts/launch_stack.py; never
// against the live site). One iteration is one visit by one person:
//
//   phone   (55%)  the phone app syncs: one to three of today's ticks go up,
//                  the changes since its cursor come down (every page)
//   web     (35%)  the web app opens (the 12 requests a page load makes,
//                  6 at a time as a browser does over HTTP/1.1), then two
//                  habits are logged, each followed by the 3 refetches the
//                  web app makes
//   settings (6%)  Settings on the phone: the account, Recent activity, devices
//   new phone (2%) a phone's first sync: everything, from cursor 0
//   sign-in  (2%)  a sign-in (a full password check) and a sign-out
//
// MODE=signin makes every visit a sign-in (the password check's capacity).
// RATE is visits per second, DURATION how long (k6's "60s").
import http from "k6/http";
import { SharedArray } from "k6/data";
import { Counter } from "k6/metrics";

const BASE = "https://web.habitspen.com/api";
const PHONE = __ENV.PHONE_VERSION || "android/3.0.0+15";
const WEB = __ENV.WEB_VERSION || "web/1.4.0";
const MODE = __ENV.MODE || "mix";
const RATE = Number(__ENV.RATE || 1);

const everyone = new SharedArray("accounts", () =>
  JSON.parse(open("/load/accounts.json")),
);
const people = new SharedArray("people", () =>
  everyone.filter((a) => !a.signs_in_only),
);
const signers = new SharedArray("signers", () =>
  everyone.filter((a) => a.signs_in_only),
);

const refused = new Counter("refused_429");
const serverErrors = new Counter("server_errors_5xx");
const otherErrors = new Counter("other_errors");

const KINDS = [
  "sync",
  "page",
  "log",
  "refetch",
  "settings",
  "first_sync",
  "sign_in",
];
const thresholds = {};
for (const kind of KINDS) {
  // Never fail the run: these only make k6 report each kind on its own.
  thresholds[`http_req_duration{kind:${kind}}`] = ["max>=0"];
}

export const options = {
  scenarios: {
    visits: {
      executor: "constant-arrival-rate",
      rate: RATE,
      timeUnit: "1s",
      duration: __ENV.DURATION || "60s",
      preAllocatedVUs: Math.max(20, RATE * 6),
      maxVUs: Math.max(100, RATE * 60),
    },
  },
  hosts: { "web.habitspen.com": __ENV.SERVER },
  insecureSkipTLSVerify: true,
  summaryTrendStats: ["avg", "med", "p(90)", "p(95)", "p(99)", "max"],
  thresholds,
  // Six connections per host at once, like a browser over HTTP/1.1.
  batchPerHost: 6,
};

function today() {
  return new Date().toISOString().slice(0, 10);
}

function daysAgo(n) {
  return new Date(Date.now() - n * 86_400_000).toISOString().slice(0, 10);
}

function count(response) {
  const status = response.status;
  if (status === 429) refused.add(1);
  else if (status >= 500) serverErrors.add(1);
  else if (status === 0 || status >= 400) otherErrors.add(1);
  return response;
}

function phoneHeaders(person) {
  return {
    Authorization: `Bearer ${person.android_token}`,
    "X-Habits-Client": PHONE,
    "Content-Type": "application/json",
  };
}

function webHeaders(person, write) {
  const headers = {
    Cookie: `habits_session=${person.web_token}`,
    "X-Habits-Client": WEB,
  };
  if (write) {
    headers["X-Requested-With"] = "habits";
    headers["Content-Type"] = "application/json";
  }
  return headers;
}

function valueFor(habit) {
  return habit.kind === "percent" ? 10 * Math.ceil(Math.random() * 10) : 100;
}

function pick(list) {
  return list[Math.floor(Math.random() * list.length)];
}

// Each person's phone remembers its cursor between visits (per k6 VU).
const cursors = {};

function sync(person, changes, kind) {
  let cursor =
    kind === "first_sync" ? 0 : (cursors[person.email] ?? person.rev);
  let more = true;
  let pages = 0;
  while (more && pages < 200) {
    const response = count(
      http.post(`${BASE}/sync`, JSON.stringify({ cursor, changes }), {
        headers: phoneHeaders(person),
        tags: { kind },
      }),
    );
    pages += 1;
    if (response.status !== 200) return;
    const body = response.json();
    cursor = body.cursor;
    more = body.more;
    changes = {};
  }
  if (kind !== "first_sync") cursors[person.email] = cursor;
}

function phoneVisit(person) {
  const day = today();
  const ticks = [];
  for (let n = 0; n < 1 + Math.floor(Math.random() * 3); n += 1) {
    const habit = pick(person.habits);
    ticks.push({
      habit_id: habit.id,
      day,
      value: valueFor(habit),
      note: "",
      updated_at: Date.now(),
    });
  }
  sync(person, { entries: ticks }, "sync");
}

function settingsVisit(person) {
  const headers = phoneHeaders(person);
  http
    .batch([
      ["GET", `${BASE}/auth/me`, null, { headers, tags: { kind: "settings" } }],
      [
        "GET",
        `${BASE}/auth/activity?offset=0&limit=6`,
        null,
        { headers, tags: { kind: "settings" } },
      ],
      [
        "GET",
        `${BASE}/auth/sessions`,
        null,
        { headers, tags: { kind: "settings" } },
      ],
    ])
    .forEach(count);
}

function webVisit(person) {
  const headers = webHeaders(person, false);
  const day = today();
  const get = (path, kind) => [
    "GET",
    `${BASE}${path}`,
    null,
    { headers, tags: { kind } },
  ];
  // What opening the web app asks for (Today, and the other screens
  // prefetched once the browser is idle).
  http
    .batch([
      get("/auth/me", "page"),
      get("/habits", "page"),
      get("/categories", "page"),
      get(`/days/${day}`, "page"),
      get(`/days/${daysAgo(1)}`, "page"),
      get(`/days/${daysAgo(-1)}`, "page"),
      get(`/stats/habits?today=${day}`, "page"),
      get(`/stats/scores?start=${daysAgo(59)}&end=${day}`, "page"),
      get(`/stats/scores?start=${daysAgo(364)}&end=${day}`, "page"),
      get(`/stats/scores?start=${day.slice(0, 8)}01&end=${day}`, "page"),
      get("/auth/sessions", "page"),
      get("/auth/activity?offset=0&limit=6", "page"),
    ])
    .forEach(count);
  // Two habits logged; after each, the web app fetches the day and the
  // statistics again.
  for (let n = 0; n < 2; n += 1) {
    const habit = pick(person.habits);
    count(
      http.put(
        `${BASE}/entries/${habit.id}/${day}`,
        JSON.stringify({ value: valueFor(habit) }),
        { headers: webHeaders(person, true), tags: { kind: "log" } },
      ),
    );
    http
      .batch([
        get(`/days/${day}`, "refetch"),
        get(`/stats/habits?today=${day}`, "refetch"),
        get(`/stats/scores?start=${daysAgo(59)}&end=${day}`, "refetch"),
      ])
      .forEach(count);
  }
}

function signInVisit() {
  const person = pick(signers);
  const response = count(
    http.post(
      `${BASE}/auth/login`,
      JSON.stringify({
        email: person.email,
        password: person.password,
        platform: "android",
        device_name: "load test",
        device_id: `load${Math.floor(Math.random() * 1e9)}`,
      }),
      {
        headers: {
          "X-Habits-Client": PHONE,
          "Content-Type": "application/json",
        },
        tags: { kind: "sign_in" },
      },
    ),
  );
  if (response.status !== 200) return;
  count(
    http.post(`${BASE}/auth/logout`, null, {
      headers: {
        Authorization: `Bearer ${response.json().token}`,
        "X-Habits-Client": PHONE,
      },
      tags: { kind: "sign_in" },
    }),
  );
}

export default function () {
  if (MODE === "signin") return signInVisit();
  const person = pick(people);
  const roll = Math.random();
  if (roll < 0.55) phoneVisit(person);
  else if (roll < 0.9) webVisit(person);
  else if (roll < 0.96) settingsVisit(person);
  else if (roll < 0.98) sync(person, {}, "first_sync");
  else signInVisit();
}
