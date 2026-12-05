import { useMemo, useState } from "react";
import type { AnalysisReport, Severity } from "../types";
import { SEVERITY_LABEL, changeTypeLabel, severityClass } from "../ui";

type Filter = "ALL" | "BREAKING" | "CRITICAL" | "HIGH" | "INFO";

interface Props {
  report: AnalysisReport;
}

export function ChangeTable({ report }: Props) {
  const [filter, setFilter] = useState<Filter>("ALL");
  const [openId, setOpenId] = useState<string | null>(null);

  const counts = useMemo(() => {
    return {
      ALL: report.changes.length,
      BREAKING: report.changes.filter((change) => change.breaking).length,
      CRITICAL: report.changes.filter((change) => change.severity === "CRITICAL").length,
      HIGH: report.changes.filter((change) => change.severity === "HIGH").length,
      INFO: report.changes.filter((change) => change.severity === "INFO").length,
    };
  }, [report.changes]);

  const rows = useMemo(() => {
    if (filter === "ALL") {
      return report.changes;
    }
    if (filter === "BREAKING") {
      return report.changes.filter((change) => change.breaking);
    }
    return report.changes.filter((change) => change.severity === (filter as Severity));
  }, [filter, report.changes]);

  return (
    <section className="card changes-card">
      <div className="card-head">
        <div>
          <h2>契约变更清单</h2>
          <p className="card-sub">
            规则引擎逐字段比对 · {counts.BREAKING} 处破坏性变更
          </p>
        </div>
        <div className="filters">
          {(
            [
              ["ALL", "全部"],
              ["BREAKING", "破坏性"],
              ["CRITICAL", "严重"],
              ["HIGH", "高"],
              ["INFO", "提示"],
            ] as [Filter, string][]
          ).map(([key, label]) => (
            <button
              key={key}
              type="button"
              className={`filter-chip ${filter === key ? "active" : ""}`}
              onClick={() => setFilter(key)}
            >
              {label}
              <span>{counts[key]}</span>
            </button>
          ))}
        </div>
      </div>

      <div className="table-wrap">
        <table className="change-table">
          <thead>
            <tr>
              <th>级别</th>
              <th>变更</th>
              <th>接口 / 位置</th>
              <th>说明</th>
            </tr>
          </thead>
          <tbody>
            {rows.map((change) => (
              <ChangeRow
                key={change.id}
                report={report}
                change={change}
                open={openId === change.id}
                onToggle={() => setOpenId(openId === change.id ? null : change.id)}
              />
            ))}
          </tbody>
        </table>
      </div>
    </section>
  );
}

function ChangeRow({
  report,
  change,
  open,
  onToggle,
}: {
  report: AnalysisReport;
  change: AnalysisReport["changes"][number];
  open: boolean;
  onToggle: () => void;
}) {
  const consumers = report.impact.consumers
    .filter((consumer) =>
      consumer.endpoints.some((endpoint) => endpoint.changeIds.includes(change.id)),
    )
    .map((consumer) => consumer.service);

  return (
    <>
      <tr className={`change-row ${open ? "open" : ""}`} onClick={onToggle}>
        <td>
          <span className={severityClass(change.severity)}>
            {SEVERITY_LABEL[change.severity]}
          </span>
        </td>
        <td>
          <div className="change-type">{changeTypeLabel(change.type)}</div>
          <div className="change-id">{change.id}</div>
        </td>
        <td>
          <div className="endpoint">
            <span className="method">{change.method.toUpperCase()}</span>
            <code>{change.path}</code>
          </div>
          <div className="location">{change.location}</div>
        </td>
        <td>
          <div className="change-detail">{change.detail}</div>
          {consumers.length > 0 && (
            <div className="hit-consumers">命中：{consumers.join("、")}</div>
          )}
        </td>
      </tr>
      {open && (
        <tr className="detail-row">
          <td colSpan={4}>
            <div className="detail-grid">
              <div>
                <span className="detail-label">旧值</span>
                <code>{change.oldValue ?? "—"}</code>
              </div>
              <div>
                <span className="detail-label">新值</span>
                <code>{change.newValue ?? "—"}</code>
              </div>
              <div className="detail-evidence">
                <span className="detail-label">证据锚点</span>
                <code>{change.evidence}</code>
              </div>
            </div>
          </td>
        </tr>
      )}
    </>
  );
}
