import { LitElement, css, html } from 'lit';
import { customElement } from 'lit/decorators.js';

@customElement('monitor-app')
export class MonitorApp extends LitElement {
  static styles = css`
    :host {
      display: block;
    }

    .shell {
      max-width: 1240px;
      margin: 32px auto;
      background-color: var(--hm-layer-surface, #ffffff);
      box-shadow: 0 1px 4px rgba(0, 0, 0, 0.12);
    }

    .header {
      border-bottom: 1px solid var(--hm-border-subtle, #e0e0e0);
      padding: 20px 24px;
    }

    h1 {
      margin: 0;
      font-size: 24px;
      font-weight: 600;
      letter-spacing: -0.2px;
      color: var(--hm-text-primary, #161616);
    }

    .subtitle {
      margin: 4px 0 0;
      font-size: 13px;
      color: var(--hm-text-secondary, #525252);
    }

    .content {
      padding: 24px;
      color: var(--hm-text-secondary, #525252);
    }

    @media (max-width: 800px) {
      .shell {
        margin: 0;
      }

      .header,
      .content {
        padding: 16px;
      }
    }
  `;

  render() {
    return html`
      <main class="shell">
        <header class="header">
          <h1>Health Monitor</h1>
          <p class="subtitle">Centralized service health and metrics monitoring</p>
        </header>
        <section class="content" aria-label="Dashboard status">
          <p>Frontend workspace initialized. Dashboard components coming next.</p>
        </section>
      </main>
    `;
  }
}

declare global {
  interface HTMLElementTagNameMap {
    'monitor-app': MonitorApp;
  }
}
