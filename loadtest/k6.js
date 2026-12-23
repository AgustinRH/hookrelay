import http from "k6/http";
import { check, sleep } from "k6";
import { Counter } from "k6/metrics";

const accepted = new Counter("hookrelay_events_accepted");

export const options = {
  scenarios: {
    ingest: {
      executor: "constant-arrival-rate",
      rate: 20,
      timeUnit: "1s",
      duration: "1m",
      preAllocatedVUs: 20,
      maxVUs: 40,
    },
  },
  thresholds: {
    http_req_failed: ["rate<0.01"],
    http_req_duration: ["p(95)<400"],
    hookrelay_events_accepted: ["count>0"],
  },
};

const BASE = __ENV.BASE_URL || "http://localhost:8080";

export function setup() {
  const session = http.post(`${BASE}/v1/demo/sessions`);
  check(session, { "demo session created": (res) => res.status === 201 });
  const sink = __ENV.SINK_URL;
  if (sink) {
    const registered = http.post(
      `${sink.replace(/\/$/, "")}/control`,
      JSON.stringify({ secret: session.json("signingSecret"), mode: "OK", delayMs: 0 }),
      { headers: { "Content-Type": "application/json" } },
    );
    check(registered, { "sink secret registered": (res) => res.status === 200 });
  }
  return { apiKey: session.json("apiKey") };
}

export default function (data) {
  const idempotencyKey = `${__VU}-${__ITER}-${Date.now()}`;
  const response = http.post(
    `${BASE}/v1/events`,
    JSON.stringify({
      type: "invoice.paid",
      payload: { invoiceId: idempotencyKey, amount: 42 },
    }),
    {
      headers: {
        "Content-Type": "application/json",
        "X-Api-Key": data.apiKey,
        "Idempotency-Key": idempotencyKey,
      },
    },
  );
  const ok = check(response, {
    "event accepted": (res) => res.status === 202,
  });
  if (ok) {
    accepted.add(1);
  }
  sleep(0.1);
}
