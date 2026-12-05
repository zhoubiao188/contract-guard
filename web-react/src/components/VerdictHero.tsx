import type { CSSProperties } from "react";
import type { AnalysisReport } from "../types";
import { VERDICT_LABEL, verdictColor } from "../ui";

interface Props {
  report: AnalysisReport;
}

export function VerdictHero({ report }: Props) {
  const color = verdictColor(report.verdict);
  const ringStyle: CSSProperties = {
    background: `conic-gradient(${color} ${report.riskScore}%, #eef1f6 0)`,
  };

  return (
    <section
      className="verdict-card fade-in"
      style={{ "--verdict-color": color } as CSSProperties}
    >
      <div className="verdict-main">
        <div className="verdict-topline">
          <span className="verdict-kicker">发布门禁结论</span>
          <span className={`source-pill ${report.verdictSource.toLowerCase()}`}>
            {report.verdictSource === "POLICY_OVERRIDE"
              ? "策略覆盖模型"
              : report.verdictSource === "MODEL"
                ? "模型判定"
                : "策略兜底"}
          </span>
          <span className="verdict-model">{report.model}</span>
        </div>

        <div className="verdict-headline">
          <span className="verdict-word" style={{ color }}>
            {report.verdict}
          </span>
          <span className="verdict-cn">{VERDICT_LABEL[report.verdict]}</span>
        </div>

        <p className="verdict-summary">{report.summary}</p>

        <div className="policy-reasons">
          {report.policy.reasons.map((reason) => (
            <span className="policy-chip" key={reason}>
              {reason}
            </span>
          ))}
        </div>
      </div>

      <div className="verdict-risk">
        <div className="risk-ring" style={ringStyle}>
          <div className="risk-ring-inner">
            <strong>{report.riskScore}</strong>
            <span>风险分</span>
          </div>
        </div>
        <div className="risk-formula" title={report.riskFormula}>
          {report.riskFormula}
        </div>
      </div>
    </section>
  );
}
