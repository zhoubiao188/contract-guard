import type { ImpactSummary } from "../types";

interface Props {
  impact: ImpactSummary;
}

export function ImpactPanel({ impact }: Props) {
  return (
    <section className="card impact-card">
      <div className="card-head">
        <div>
          <h2>影响面</h2>
          <p className="card-sub">{impact.source}</p>
        </div>
        <span className="card-tag">服务依赖图</span>
      </div>

      <div className="impact-metrics">
        <Metric value={impact.consumers.length} label="下游服务" />
        <Metric value={impact.totalRps} label="合计 RPS" />
        <Metric value={impact.p0Count} label="P0 服务" tone="danger" />
        <Metric value={impact.affectedEndpoints} label="受影响调用" />
      </div>

      <div className="consumer-grid">
        {impact.consumers.map((consumer) => (
          <div className="consumer" key={consumer.service}>
            <div className="consumer-head">
              <div>
                <strong>{consumer.service}</strong>
                <span>{consumer.team}</span>
              </div>
              <span className={`crit crit-${consumer.criticality.toLowerCase()}`}>
                {consumer.criticality}
              </span>
            </div>
            <div className="consumer-meta">
              {consumer.rps} RPS · {consumer.owner}
            </div>
            {consumer.endpoints.map((endpoint) => (
              <div className="endpoint-impact" key={endpoint.endpoint}>
                <code>{endpoint.endpoint}</code>
                <span className="change-ids">{endpoint.changeIds.join(" ")}</span>
                {endpoint.notes.map((note) => (
                  <p key={note}>{note}</p>
                ))}
              </div>
            ))}
          </div>
        ))}
      </div>
    </section>
  );
}

function Metric({
  value,
  label,
  tone,
}: {
  value: number;
  label: string;
  tone?: "danger";
}) {
  return (
    <div className={`impact-metric ${tone === "danger" ? "danger" : ""}`}>
      <strong>{value}</strong>
      <span>{label}</span>
    </div>
  );
}
