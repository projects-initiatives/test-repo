import { css } from 'lit';

export const dashboardStyles = css`
  :host { display: block; }
  * { box-sizing: border-box; }
  main {
    max-width: 1240px;
    margin: 32px auto;
    background: var(--hm-layer-surface);
    box-shadow: 0 1px 5px #0002;
    overflow-wrap: anywhere;
    --gap: 24px;
    --line: 1px solid var(--hm-border-subtle);
  }
  header, .scope, .controls, .heading {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 12px;
  }
  header, .scope { justify-content: space-between; padding: 20px var(--gap); }
  header { border-bottom: var(--line); }
  h1, h2 { margin: 0; font-size: 24px; font-weight: 600; }
  h2 { font-size: 20px; }
  h3 { margin: 22px 0 8px; font-size: 16px; }
  .muted, .scope span { color: var(--hm-text-secondary); font-size: 13px; }
  .scope { padding-bottom: 12px; }
  .scope strong { text-transform: uppercase; letter-spacing: 1px; font-size: 12px; }
  .controls { gap: 8px; }
  select, button { cursor: pointer; font: inherit; color: inherit; border: 0; }
  select {
    background: var(--hm-layer-bg);
    border-bottom: 1px solid var(--hm-border-strong);
    padding: 0 12px;
    height: 40px;
  }
  .refresh { background: var(--hm-accent-blue); color: white; padding: 0 18px; height: 40px; }
  .refresh span { font-size: 18px; vertical-align: middle; margin-right: 6px; }
  .refresh:hover { background: #0043ce; }
  .refresh:disabled { background: var(--hm-text-secondary); cursor: wait; }
  :focus-visible { outline: 2px solid var(--hm-accent-blue); outline-offset: -2px; }
  section { display: flex; flex-direction: column; padding: 0 var(--gap) var(--gap); }
  section > p, [role=alert] { padding: 16px; background: var(--hm-layer-bg); }
  [role=alert] { margin: 16px var(--gap); background: var(--hm-status-red-bg); }
  .service {
    display: grid;
    grid-template-columns: 1fr 160px 1.6fr auto;
    gap: 12px;
    align-items: center;
    text-align: left;
    background: white;
    padding: 16px;
    border-bottom: var(--line);
  }
  .service:hover { background: var(--hm-layer-bg); }
  .service[aria-expanded=true] {
    background: var(--hm-selected-bg);
    box-shadow: inset 4px 0 var(--hm-accent-blue);
  }
  .GREEN, .OK { --ink: #14652e; --fill: #defbe6; --edge: var(--hm-status-green); }
  .AMBER { --ink: #705300; --fill: var(--hm-status-amber-bg); --edge: var(--hm-status-amber); }
  .UNDETERMINED, .PENDING { --ink: #393939; --fill: var(--hm-layer-bg); --edge: var(--hm-border-strong); }
  .excluded { font-size: 12px; color: var(--hm-text-secondary); text-transform: none; }
  tr.out-of-scope {
    background: var(--hm-layer-bg);
    color: var(--hm-text-secondary);
  }
  .RED, .ERROR { --ink: #a2191f; --fill: var(--hm-status-red-bg); --edge: var(--hm-status-red); }
  .badge, td[class]:not(.capitalize) { color: var(--ink); font-weight: 600; }
  .badge { background: var(--fill); padding: 4px 10px; border-radius: 16px; width: fit-content; font-size: 12px; }
  .badge span { margin-right: 4px; }
  time { font-variant-numeric: tabular-nums; white-space: nowrap; }
  article { order: 1; padding-top: var(--gap); }
  .scroll { overflow-x: auto; }
  table { width: 100%; border-collapse: collapse; text-align: left; font-size: 13px; }
  th, td { padding: 12px; border-bottom: var(--line); overflow-wrap: normal; }
  th { background: var(--hm-layer-bg); white-space: nowrap; }
  .capitalize { text-transform: capitalize; }
  aside { margin-top: 20px; padding: 14px 16px; background: var(--fill); border-left: 4px solid var(--edge); }
  aside strong { display: block; margin-bottom: 4px; }
  @media (max-width: 800px) {
    main { margin: 0; --gap: 16px; }
    .controls { width: 100%; }
    select, .refresh { flex: 1 1 auto; }
    .service { grid-template-columns: minmax(0, 1fr) auto; gap: 6px; padding: 12px; }
    .service .muted { grid-column: 1 / -1; }
    article { order: 0; padding-bottom: 16px; border-bottom: var(--line); }
  }
`;
