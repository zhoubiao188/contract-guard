import type { Catalog } from "../types";

interface Props {
  catalog: Catalog | null;
  fromVersion: string;
  toVersion: string;
  running: boolean;
  onFromChange: (value: string) => void;
  onToChange: (value: string) => void;
  onSwap: () => void;
  onRun: () => void;
}

export function ControlPanel({
  catalog,
  fromVersion,
  toVersion,
  running,
  onFromChange,
  onToChange,
  onSwap,
  onRun,
}: Props) {
  const service = catalog?.services[0];
  const versions = service?.versions ?? [];

  return (
    <div className="control-card">
      <div className="control-title">
        <span className="control-kicker">发布候选</span>
        <strong>{service?.name ?? "加载中…"}</strong>
        <span className="control-sub">{service?.description}</span>
      </div>

      <div className="version-row">
        <label>
          <span>基准版本</span>
          <select
            value={fromVersion}
            onChange={(event) => onFromChange(event.target.value)}
            disabled={running}
          >
            {versions.map((version) => (
              <option key={version.version} value={version.version}>
                {version.version} · {version.note}
              </option>
            ))}
          </select>
        </label>

        <button
          type="button"
          className="swap-button"
          onClick={onSwap}
          disabled={running}
          aria-label="交换版本"
        >
          ⇄
        </button>

        <label>
          <span>目标版本</span>
          <select
            value={toVersion}
            onChange={(event) => onToChange(event.target.value)}
            disabled={running}
          >
            {versions.map((version) => (
              <option key={version.version} value={version.version}>
                {version.version} · {version.note}
              </option>
            ))}
          </select>
        </label>
      </div>

      <button type="button" className="run-button" onClick={onRun} disabled={running}>
        {running ? (
          <>
            <span className="spinner" /> Agent 正在取证…
          </>
        ) : (
          <>开始契约体检</>
        )}
      </button>

      <div className="control-foot">
        <span className="pulse-dot" />
        经 Spring Cloud Gateway 转发 · 模型 {catalog?.model ?? "deterministic-mock"}
      </div>
    </div>
  );
}
