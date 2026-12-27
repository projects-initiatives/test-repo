import { html } from 'lit';
import type { MonitoredService, ServiceStatus, WatchedMetricResult } from '../models/monitor';

const icons = { UNDETERMINED: '?', GREEN: '✓', AMBER: '▲', RED: '✕' };

export function statusIndicator(value: ServiceStatus) {
  const status = value ?? 'UNDETERMINED';
  return html`<span class="badge ${status}"><span aria-hidden="true">${icons[status]}</span> ${status}</span>`;
}

export function timestamp(value: string | null) {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '—';
  return html`<time datetime=${value} title=${date.toLocaleString()}>
    ${date.toLocaleTimeString('en-GB')}</time>`;
}

// 17 significant digits preserve the original JavaScript number on a round trip.
const numberFormat = new Intl.NumberFormat('en-US', { maximumSignificantDigits: 17 });

function formatNumber(value: number) {
  const magnitude = Math.abs(value);
  if (magnitude >= 1e16 || (magnitude > 0 && magnitude < 1e-6)) return value.toExponential();
  return numberFormat.format(value);
}

function metricValue({ formattedValue, value, unit }: WatchedMetricResult) {
  const display = formattedValue ?? (value == null ? undefined : formatNumber(value));
  if (!display) return '—';
  return unit && !display.endsWith(unit) ? `${display} ${unit}` : display;
}

function thresholds(metric: WatchedMetricResult) {
  return metric.thresholds.map(limit => limit.formatted ??
    [limit.operator, formatNumber(limit.value), limit.unit ?? metric.unit].filter(part => part != null).join(' ')
  ).join(' or ');
}

function excluded(included: boolean) {
  return included ? '' : html`<div class="excluded">Excluded from scope</div>`;
}

export function serviceDetails(service: MonitoredService) {
  const { healthChecks, metrics } = service;
  return html`
    <article aria-label=${service.name}>
      <div class="heading">
        <h2>${service.name}</h2>${statusIndicator(service.status)}
      </div>
      <div class="muted">${service.baseUrl}${service.port ? ':' + service.port : ''}
        · Interval ${service.pollingInterval} · Last evaluated ${timestamp(service.lastEvaluatedAt)}</div>

      <h3>Health checks</h3>
      ${healthChecks.length ? html`
        <div class="scroll" tabindex="0">
          <table aria-label="Health checks">
            <thead><tr><th>Type</th><th>Endpoint</th><th>Result</th><th>Last check</th><th>Duration</th><th>Error</th></tr></thead>
            <tbody>${healthChecks.map(check => html`
              <tr class=${check.includedInScope ? '' : 'out-of-scope'}>
                <td class="capitalize">${check.type}${excluded(check.includedInScope)}</td><td><code>${check.endpoint}</code></td>
                <td class=${check.outcome === 'UP' ? 'GREEN' : check.outcome === 'PENDING' ? 'PENDING' : 'RED'}>${check.outcome}
                  ${check.httpStatus ? html`<div>HTTP ${check.httpStatus}</div>` : ''}</td>
                <td>${timestamp(check.lastCheckedAt)}</td>
                <td>${check.durationMs == null ? '—' : check.durationMs + ' ms'}</td>
                <td>${check.error ?? '—'}</td>
              </tr>`)}</tbody>
          </table>
        </div>` : html`<p>No health checks in this scope.</p>`}

      <h3>Watched metrics</h3>
      ${metrics.length ? html`
        <div class="scroll" tabindex="0">
          <table aria-label="Watched metrics">
            <thead><tr><th>Metric</th><th>Type</th><th>Value</th><th>Threshold</th>
              <th>Criticality</th><th>State</th><th>Last sampled</th><th>Duration</th><th>Error</th></tr></thead>
            <tbody>${metrics.map(metric => html`
              <tr class=${metric.includedInScope ? '' : 'out-of-scope'}>
                <td><code>${metric.name}</code><div>${metric.endpoint}</div>${excluded(metric.includedInScope)}</td><td>${metric.type}</td>
                <td>${metricValue(metric)}</td>
                <td>${thresholds(metric)}</td><td class="capitalize">${metric.criticality}</td>
                <td class=${metric.state}>${metric.state}</td><td>${timestamp(metric.lastSampledAt)}</td>
                <td>${metric.durationMs == null ? '—' : metric.durationMs + ' ms'}</td>
                <td>${metric.error ?? '—'}</td>
              </tr>`)}</tbody>
          </table>
        </div>` : html`<p>No watched metrics in this scope.</p>`}

      <aside class=${service.status ?? 'UNDETERMINED'}><strong>Why this status?</strong>
        <div>${service.statusExplanation}</div>
      </aside>
    </article>
  `;
}
