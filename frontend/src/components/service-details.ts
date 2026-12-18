import { html } from 'lit';
import type { MonitoredService, ServiceStatus, WatchedMetricResult } from '../models/monitor';

const icons = { GREEN: '✓', AMBER: '▲', RED: '✕' };

export function statusIndicator(status: ServiceStatus) {
  return html`<span class="badge ${status}"><span aria-hidden="true">${icons[status]}</span> ${status}</span>`;
}

export function timestamp(value: string) {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '—';
  return html`<time datetime=${value} title=${date.toLocaleString()}>
    ${date.toLocaleTimeString('en-GB')}</time>`;
}

function metricValue({ formattedValue, value, unit }: WatchedMetricResult) {
  const display = formattedValue ?? value?.toString();
  if (!display) return '—';
  return unit && !display.endsWith(unit) ? `${display} ${unit}` : display;
}

function threshold({ threshold: limit }: WatchedMetricResult) {
  return limit.formatted ?? [limit.operator, limit.value, limit.unit,
    limit.window && `/ ${limit.window}`].filter(part => part != null).join(' ');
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
              <tr>
                <td class="capitalize">${check.type}</td><td><code>${check.endpoint}</code></td>
                <td class=${check.outcome === 'UP' ? 'GREEN' : 'RED'}>${check.outcome}</td>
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
              <th>Criticality</th><th>State</th><th>Last sampled</th></tr></thead>
            <tbody>${metrics.map(metric => html`
              <tr>
                <td><code>${metric.name}</code></td><td>${metric.type}</td>
                <td>${metricValue(metric)}
                  ${metric.error ?? ''}</td>
                <td>${threshold(metric)}</td><td class="capitalize">${metric.criticality}</td>
                <td class=${metric.state}>${metric.state}</td><td>${timestamp(metric.lastSampledAt)}</td>
              </tr>`)}</tbody>
          </table>
        </div>` : html`<p>No watched metrics in this scope.</p>`}

      <aside class=${service.status}><strong>Why this status?</strong>
        <div>${service.statusExplanation}</div>
      </aside>
    </article>
  `;
}
