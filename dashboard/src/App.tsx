import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { api, Attempt, DeliveryDetail, DeliverySummary, DemoSession, MetricsSummary, Receipt, SinkControl } from "./api";

const MODES: SinkControl["mode"][] = ["OK", "FAIL", "RATE_LIMIT", "TIMEOUT", "SLOW"];

export default function App() {
  const [session, setSession] = useState<DemoSession | null>(null);
  const [deliveries, setDeliveries] = useState<DeliverySummary[]>([]);
  const [selected, setSelected] = useState<DeliveryDetail | null>(null);
  const [metrics, setMetrics] = useState<MetricsSummary | null>(null);
  const [sink, setSink] = useState<SinkControl | null>(null);
  const [receipts, setReceipts] = useState<Receipt[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const sessionEpoch = useRef(0);

  const refresh = useCallback(async (apiKey: string, selectedId?: string) => {
    const [nextDeliveries, nextMetrics, nextSink, nextReceipts] = await Promise.all([
      api.deliveries(apiKey),
      api.metrics(apiKey),
      api.sinkControl(),
      api.receipts(),
    ]);
    setDeliveries(nextDeliveries);
    setMetrics(nextMetrics);
    setSink(nextSink);
    setReceipts(nextReceipts);
    if (selectedId) {
      setSelected(await api.delivery(apiKey, selectedId));
    }
  }, []);

  useEffect(() => {
    const epoch = ++sessionEpoch.current;
    api.createSession()
      .then(async (created) => {
        if (epoch !== sessionEpoch.current) return;
        await api.updateSink({ secret: created.signingSecret, mode: "OK", delayMs: 0 });
        if (epoch !== sessionEpoch.current) return;
        setSession(created);
        await refresh(created.apiKey);
      })
      .catch((err: Error) => {
        if (epoch === sessionEpoch.current) setError(err.message);
      });
  }, [refresh]);

  useEffect(() => {
    if (!session) return;
    const timer = window.setInterval(() => {
      refresh(session.apiKey, selected?.delivery.id).catch((err: Error) => setError(err.message));
    }, 1500);
    return () => window.clearInterval(timer);
  }, [session, selected?.delivery.id, refresh]);

  const latestAttempt: Attempt | undefined = selected?.attempts.at(-1);
  const sessionEventIds = useMemo(() => new Set(deliveries.map((delivery) => delivery.eventId)), [deliveries]);
  const sessionReceipt = receipts.find((receipt) => receipt.eventId != null && sessionEventIds.has(receipt.eventId));

  const successPct = useMemo(() => {
    if (!metrics) return "—";
    return `${Math.round(metrics.successRate * 100)}%`;
  }, [metrics]);

  async function sendEvent() {
    if (!session) return;
    setBusy(true);
    setError(null);
    try {
      await api.sendEvent(session.apiKey, crypto.randomUUID());
      await refresh(session.apiKey, selected?.delivery.id);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Unable to send event");
    } finally {
      setBusy(false);
    }
  }

  async function setMode(mode: SinkControl["mode"]) {
    if (!session) return;
    setError(null);
    const delayMs = mode === "SLOW" ? 1200 : 0;
    await api.updateSink({ mode, delayMs, secret: session.signingSecret });
    await refresh(session.apiKey, selected?.delivery.id);
  }

  async function replay(id: string) {
    if (!session) return;
    setBusy(true);
    try {
      await api.replay(session.apiKey, id);
      await refresh(session.apiKey, id);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Replay failed");
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="page">
      <header className="top">
        <div>
          <p className="eyebrow">Reliable webhook delivery</p>
          <h1>HookRelay</h1>
          <p className="lede">
            Ingest once, deliver with HMAC signatures, retry with backoff, and recover from the dead letter queue.
          </p>
        </div>
        <button className="primary" onClick={sendEvent} disabled={!session || busy}>
          Send test event
        </button>
      </header>

      {error && <p className="error">{error}</p>}

      <section className="metrics">
        <Metric label="Deliveries / min" value={metrics ? String(metrics.deliveriesLastMinute) : "—"} />
        <Metric label="Success rate" value={successPct} />
        <Metric label="p95 latency" value={metrics ? `${Math.round(metrics.p95LatencyMs)} ms` : "—"} />
        <Metric label="DLQ depth" value={metrics ? String(metrics.dlqDepth) : "—"} />
        <Metric label="Open circuits" value={metrics ? String(metrics.openCircuits) : "—"} />
      </section>

      <section className="panel">
        <div className="panel-head">
          <h2>Demo receiver</h2>
          <p>Force failures to watch retries, the circuit breaker, and DLQ in real time.</p>
        </div>
        <div className="modes">
          {MODES.map((mode) => (
            <button
              key={mode}
              className={sink?.mode === mode ? "chip active" : "chip"}
              onClick={() => setMode(mode)}
              disabled={!session}
            >
              {labelFor(mode)}
            </button>
          ))}
        </div>
        <p className="hint">
          Current sink mode: <strong>{sink?.mode ?? "…"}</strong>
          {sessionReceipt ? ` · last signature ${sessionReceipt.signatureValid ? "valid" : "invalid"}` : ""}
        </p>
      </section>

      <div className="grid">
        <section className="panel">
          <div className="panel-head">
            <h2>Deliveries</h2>
            <p>Attempt count, HTTP status, and latency update live.</p>
          </div>
          <table>
            <thead>
              <tr>
                <th>Status</th>
                <th>Attempts</th>
                <th>HTTP</th>
                <th>Latency</th>
                <th></th>
              </tr>
            </thead>
            <tbody>
              {deliveries.map((delivery) => (
                <tr key={delivery.id} className={selected?.delivery.id === delivery.id ? "selected" : ""}>
                  <td>
                    <button className="link" onClick={() => session && api.delivery(session.apiKey, delivery.id).then(setSelected)}>
                      {delivery.status}
                    </button>
                  </td>
                  <td>{delivery.attemptCount}</td>
                  <td>{delivery.lastHttpStatus ?? "—"}</td>
                  <td>{delivery.lastLatencyMs != null ? `${delivery.lastLatencyMs} ms` : "—"}</td>
                  <td>
                    {(delivery.status === "DLQ" || delivery.status === "RETRY_SCHEDULED") && (
                      <button className="small" onClick={() => replay(delivery.id)} disabled={busy}>
                        Replay
                      </button>
                    )}
                  </td>
                </tr>
              ))}
              {deliveries.length === 0 && (
                <tr>
                  <td colSpan={5} className="empty">No deliveries yet. Send a test event.</td>
                </tr>
              )}
            </tbody>
          </table>
        </section>

        <section className="panel">
          <div className="panel-head">
            <h2>Attempt detail</h2>
            <p>HMAC headers and per-attempt latency.</p>
          </div>
          {!selected && <p className="empty">Select a delivery to inspect signatures and retries.</p>}
          {selected && (
            <div className="detail">
              <p><span>Status</span>{selected.delivery.status}</p>
              <p><span>Event</span>{selected.eventType}</p>
              <p><span>Destination</span>{selected.endpointUrl}</p>
              {latestAttempt && (
                <>
                  <p><span>Signature</span><code>{latestAttempt.signatureHeader}</code></p>
                  <p><span>Timestamp</span><code>{latestAttempt.timestampHeader}</code></p>
                  <p><span>Event id</span><code>{latestAttempt.eventIdHeader}</code></p>
                </>
              )}
              <ol className="attempts">
                {selected.attempts.map((attempt) => (
                  <li key={attempt.id}>
                    #{attempt.attemptNumber} · {attempt.httpStatus ?? "no response"} · {attempt.latencyMs ?? 0} ms
                    {attempt.error ? ` · ${attempt.error}` : ""}
                  </li>
                ))}
              </ol>
            </div>
          )}
        </section>
      </div>
    </div>
  );
}

function Metric({ label, value }: { label: string; value: string }) {
  return (
    <div className="metric">
      <p>{label}</p>
      <strong>{value}</strong>
    </div>
  );
}

function labelFor(mode: SinkControl["mode"]) {
  switch (mode) {
    case "OK":
      return "200 OK";
    case "FAIL":
      return "Force 500";
    case "RATE_LIMIT":
      return "Force 429";
    case "TIMEOUT":
      return "Force timeout";
    case "SLOW":
      return "Slow 1.2s";
  }
}
