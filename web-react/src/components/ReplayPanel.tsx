import type { ReplaySummary } from "../types";

const KIND_LABEL: Record<string, string> = {
  MISSING_REQUIRED_FIELD: "缺少必填字段",
  MISSING_REQUIRED_PARAM: "缺少必填参数",
  ENUM_NOT_ALLOWED: "枚举不合法",
  TYPE_MISMATCH: "类型不匹配",
  UNKNOWN_ENDPOINT: "接口不存在",
};

interface Props {
  replay: ReplaySummary;
}

export function ReplayPanel({ replay }: Props) {
  const passRate = replay.total === 0 ? 0 : Math.round((replay.passed / replay.total) * 100);

  return (
    <section className="card replay-card">
      <div className="card-head">
        <div>
          <h2>流量回放</h2>
          <p className="card-sub">
            {replay.source} · {replay.window}
          </p>
        </div>
        <span className={`card-tag ${replay.failed > 0 ? "danger" : "ok"}`}>
          通过率 {passRate}%
        </span>
      </div>

      <div className="replay-stats">
        <div className="replay-bar">
          <div
            className="replay-bar-pass"
            style={{ width: `${passRate}%` }}
          />
        </div>
        <div className="replay-numbers">
          <span>
            通过 <strong>{replay.passed}</strong>
          </span>
          <span>
            失败 <strong className="danger-text">{replay.failed}</strong>
          </span>
          <span>
            样本 <strong>{replay.total}</strong>
          </span>
        </div>
      </div>

      <div className="violation-list">
        {replay.violations.map((violation) => (
          <div className="violation" key={`${violation.sampleId}-${violation.field}-${violation.kind}`}>
            <div className="violation-head">
              <span className="violation-kind">
                {KIND_LABEL[violation.kind] ?? violation.kind}
              </span>
              <code>{violation.field}</code>
              <span className="violation-sample">
                {violation.sampleId} · {violation.consumer}
              </span>
            </div>
            <p>{violation.message}</p>
          </div>
        ))}
        {replay.violations.length === 0 && (
          <div className="empty-inline">所有录制请求都能通过新契约校验。</div>
        )}
      </div>
    </section>
  );
}
