export type DeliveryStatus = "PENDING" | "DELIVERING" | "RETRY_SCHEDULED" | "SUCCEEDED" | "DLQ";

export interface DemoSession {
  apiKey: string;
  tenantId: string;
  endpointId: string;
  endpointUrl: string;
  signingSecret: string;
  sinkControlUrl: string;
}

export interface DeliverySummary {
  id: string;
  eventId: string;
  endpointId: string;
  status: DeliveryStatus;
  attemptCount: number;
  lastHttpStatus: number | null;
  lastLatencyMs: number | null;
  lastError: string | null;
  nextAttemptAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface Attempt {
  id: string;
  attemptNumber: number;
  httpStatus: number | null;
  latencyMs: number | null;
  responseExcerpt: string | null;
  signatureHeader: string | null;
  timestampHeader: string | null;
  eventIdHeader: string | null;
  error: string | null;
  createdAt: string;
}

export interface DeliveryDetail {
  delivery: DeliverySummary;
  eventType: string;
  payload: unknown;
  endpointUrl: string;
  attempts: Attempt[];
}

export interface MetricsSummary {
  deliveriesLastMinute: number;
  successRate: number;
  p95LatencyMs: number;
  dlqDepth: number;
  openCircuits: number;
}

export interface SinkControl {
  mode: "OK" | "FAIL" | "RATE_LIMIT" | "TIMEOUT" | "SLOW";
  delayMs: number;
  secret: string;
}

export interface Receipt {
  receivedAt: string;
  mode: string;
  eventId: string | null;
  timestamp: string | null;
  signature: string | null;
  signatureValid: boolean;
  payload: string;
}

async function request<T>(path: string, init: RequestInit = {}, apiKey?: string): Promise<T> {
  const headers = new Headers(init.headers);
  headers.set("Accept", "application/json");
  if (init.body && !headers.has("Content-Type")) {
    headers.set("Content-Type", "application/json");
  }
  if (apiKey) {
    headers.set("X-Api-Key", apiKey);
  }
  const response = await fetch(path, { ...init, headers });
  if (!response.ok) {
    const text = await response.text();
    throw new Error(text || `${response.status} ${response.statusText}`);
  }
  if (response.status === 204) {
    return undefined as T;
  }
  return (await response.json()) as T;
}

export const api = {
  createSession: () => request<DemoSession>("/v1/demo/sessions", { method: "POST" }),
  sendEvent: (apiKey: string, idempotencyKey: string) =>
    request("/v1/events", {
      method: "POST",
      headers: { "Idempotency-Key": idempotencyKey },
      body: JSON.stringify({
        type: "invoice.paid",
        payload: { invoiceId: `inv_${Date.now()}`, amount: 42, currency: "EUR" },
      }),
    }, apiKey),
  deliveries: (apiKey: string) => request<DeliverySummary[]>("/v1/deliveries?limit=40", {}, apiKey),
  delivery: (apiKey: string, id: string) => request<DeliveryDetail>(`/v1/deliveries/${id}`, {}, apiKey),
  replay: (apiKey: string, id: string) =>
    request<DeliverySummary>(`/v1/deliveries/${id}/replay`, { method: "POST" }, apiKey),
  metrics: (apiKey: string) => request<MetricsSummary>("/v1/metrics/summary", {}, apiKey),
  sinkControl: () => request<SinkControl>("/sink/control"),
  updateSink: (control: Partial<SinkControl>) =>
    request<SinkControl>("/sink/control", { method: "POST", body: JSON.stringify(control) }),
  receipts: () => request<Receipt[]>("/sink/receipts"),
};
