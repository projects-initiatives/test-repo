# Health Monitor — Frontend REST API Contract (Draft Proposal)

**Status:** Draft Proposal (not yet agreed with the backend team)

This document captures the provisional REST contract expected by [`src/api/monitor-api.ts`](./src/api/monitor-api.ts). All UI components consume the internal domain types in [`src/models/monitor.ts`](./src/models/monitor.ts), so any final changes agreed with backend developers only require updating the adapter in `src/api/monitor-api.ts`.

---

## 1. Provisional Endpoint

### `GET /api/services`

Returns all configured services along with their latest evaluated health checks, watched metrics, overall status, and status explanation for the requested filter scope (`EVAL-06`, `EVAL-07`, `UX-01`–`UX-06`).

#### Query Parameters (always sent explicitly)

| Parameter | Allowed values | Default | Description |
|---|---|---|---|
| `healthCheckType` | `all`, `startup`, `readiness`, `liveness` | `all` | Health check scope used to evaluate service status |
| `metricCriticality` | `all`, `amber`, `red` | `all` | Metric criticality scope used to evaluate service status |

#### Example Response (`200 OK`, `application/json`)

```json
{
  "refreshedAt": "2026-12-09T14:32:05Z",
  "appliedFilters": {
    "healthCheckType": "all",
    "metricCriticality": "all"
  },
  "services": [
    {
      "id": "payments-api",
      "name": "Payments API",
      "baseUrl": "https://payments.internal",
      "port": 8443,
      "pollingInterval": "30s",
      "status": "AMBER",
      "summaryReason": "1 amber metric",
      "statusExplanation": "payment_declines_total breached its amber threshold. No health checks or red metrics are failing.",
      "lastEvaluatedAt": "2026-12-09T14:32:01Z",
      "healthChecks": [
        {
          "type": "readiness",
          "endpoint": "/q/health/ready",
          "outcome": "UP",
          "lastCheckedAt": "2026-12-09T14:32:01Z",
          "durationMs": 82,
          "error": null
        }
      ],
      "metrics": [
        {
          "name": "payment_declines_total",
          "endpoint": "/q/metrics",
          "type": "Counter",
          "value": 1024,
          "unit": "declines",
          "formattedValue": "1,024",
          "threshold": {
            "operator": ">=",
            "value": 1000,
            "unit": "declines",
            "window": "5m",
            "formatted": ">= 1,000 / 5m"
          },
          "criticality": "amber",
          "state": "AMBER",
          "lastSampledAt": "2026-12-09T14:32:01Z"
        }
      ]
    }
  ]
}
```

#### Error Responses
- Non-2xx status codes (e.g., `400`, `500`, `503`) are surfaced by `HttpMonitorApi` as `MonitorApiError` (`code: 'HTTP_ERROR'`) with a safe message (no secrets exposed per `OPS-03`).
- Malformed JSON or missing required fields (`services` array, `id`, `name`, `status`, etc.) raise `MonitorApiError` (`code: 'INVALID_RESPONSE'`).

---

## 2. Open Items to Align with Backend Team

1. **Base path & route:** confirm `/api/services` vs. another Quarkus `@Path` prefix (and update `vite.config.ts` dev proxy if needed).
2. **Single snapshot vs. split endpoints:** confirm whether `GET /api/services` returns full check/metric details or if a separate `GET /api/services/{id}` detail endpoint is preferred.
3. **Field naming & enums:** confirm exact JSON property names and enum casing (`GREEN`/`AMBER`/`RED`, `UP`/`DOWN`/`UNREACHABLE`/`TIMED_OUT`/`INVALID_RESPONSE`, `amber`/`red`).
4. **Timestamps:** confirm ISO-8601 UTC format (`2026-12-09T14:32:01Z`) for `refreshedAt`, `lastEvaluatedAt`, `lastCheckedAt`, and `lastSampledAt`.
