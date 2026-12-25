import { afterEach, describe, expect, it } from 'vitest';
import '../src/components/monitor-app';
import { MockMonitorApi } from '../src/mocks/mock-monitor-data';

describe('monitor-app', () => {
  afterEach(() => {
    document.body.innerHTML = '';
  });

  it('registers the monitor-app custom element', () => {
    expect(customElements.get('monitor-app')).toBeDefined();
  });

  it('renders the Health Monitor heading', async () => {
    const el = document.createElement('monitor-app');
    el.dataSource = new MockMonitorApi({ delayMs: 0 });
    document.body.appendChild(el);
    await el.updateComplete;

    const heading = el.shadowRoot?.querySelector('h1');
    expect(heading?.textContent).toContain('Health Monitor');
  });
});
