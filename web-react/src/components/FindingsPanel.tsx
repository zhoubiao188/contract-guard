import type { AnalysisReport } from "../types";
import { SEVERITY_LABEL, severityClass } from "../ui";

interface Props {
  report: AnalysisReport;
}

export function FindingsPanel({ report }: Props) {
  return (
    <div className="findings-grid">
      <section className="card findings-card">
        <div className="card-head">
          <div>
            <h2>关键发现</h2>
            <p className="card-sub">每条结论都绑定变更 ID 或工具证据</p>
          </div>
          <span className="card-tag">{report.findings.length} 条</span>
        </div>

        <div className="finding-list">
          {report.findings.map((finding) => (
            <div className="finding" key={finding.id}>
              <span className={severityClass(finding.severity)}>
                {SEVERITY_LABEL[finding.severity]}
              </span>
              <div className="finding-body">
                <strong>{finding.title}</strong>
                <p>{finding.detail}</p>
                <div className="evidence-row">
                  {finding.evidence.map((item) => (
                    <code key={item}>{item}</code>
                  ))}
                </div>
              </div>
            </div>
          ))}
        </div>
      </section>

      <div className="stack">
        <section className="card">
          <div className="card-head">
            <div>
              <h2>迁移清单</h2>
              <p className="card-sub">按下游实际调用生成</p>
            </div>
          </div>
          <ol className="step-list">
            {report.migrationSteps.map((step) => (
              <li key={step}>{step}</li>
            ))}
          </ol>
        </section>

        <section className="card">
          <div className="card-head">
            <div>
              <h2>发布节奏</h2>
              <p className="card-sub">即使策略放行，也必须灰度</p>
            </div>
          </div>
          <ul className="plan-list">
            {report.rolloutPlan.map((step) => (
              <li key={step}>{step}</li>
            ))}
          </ul>
        </section>
      </div>
    </div>
  );
}
