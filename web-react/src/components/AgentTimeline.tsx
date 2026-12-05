import { useEffect, useRef } from "react";
import type { AgentEvent } from "../types";
import { timeMs } from "../ui";

const EVENT_META: Record<string, { icon: string; tone: string }> = {
  "analysis.started": { icon: "▶", tone: "indigo" },
  "facts.ready": { icon: "≡", tone: "slate" },
  "model.thought": { icon: "◌", tone: "slate" },
  "tool.call": { icon: "▸", tone: "indigo" },
  "tool.result": { icon: "✓", tone: "green" },
  "policy.override": { icon: "!", tone: "red" },
  "report.ready": { icon: "★", tone: "green" },
  "analysis.done": { icon: "●", tone: "green" },
  "analysis.failed": { icon: "×", tone: "red" },
};

interface Props {
  events: AgentEvent[];
  running: boolean;
}

export function AgentTimeline({ events, running }: Props) {
  const listRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const node = listRef.current;
    if (node) {
      node.scrollTo({ top: node.scrollHeight, behavior: "smooth" });
    }
  }, [events.length]);

  return (
    <aside className="card timeline-card">
      <div className="card-head">
        <div>
          <h2>Agent 执行轨迹</h2>
          <p className="card-sub">每一次工具调用都可回放</p>
        </div>
        <span className={`live-pill ${running ? "on" : ""}`}>
          {running ? "LIVE" : "IDLE"}
        </span>
      </div>

      <div className="timeline" ref={listRef}>
        {events.length === 0 && (
          <div className="timeline-empty">
            <div className="empty-orbit" />
            <p>等待一次契约体检</p>
            <span>点击「开始契约体检」，Agent 会依次调用 diff、影响面、回放与策略工具。</span>
          </div>
        )}

        {events.map((event) => {
          const meta = EVENT_META[event.type] ?? { icon: "·", tone: "slate" };
          const payload = event.data?.data;
          return (
            <div className={`timeline-item tone-${meta.tone}`} key={event.seq}>
              <div className="timeline-rail">
                <span className="timeline-dot">{meta.icon}</span>
              </div>
              <div className="timeline-body">
                <div className="timeline-head">
                  <strong>{event.title}</strong>
                  <time>{timeMs(event.at)}</time>
                </div>
                <p>{event.detail}</p>
                {payload != null && (
                  <details className="timeline-payload">
                    <summary>查看工具返回</summary>
                    <pre>{previewJson(payload)}</pre>
                  </details>
                )}
              </div>
            </div>
          );
        })}
      </div>
    </aside>
  );
}

function previewJson(value: unknown): string {
  try {
    const text = JSON.stringify(value, null, 2);
    return text.length > 2600 ? `${text.slice(0, 2600)}\n…` : text;
  } catch {
    return String(value);
  }
}
