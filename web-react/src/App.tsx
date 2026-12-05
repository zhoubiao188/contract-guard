import { useCallback, useEffect, useRef, useState } from "react";
import {
  getCatalog,
  startAnalysis,
  subscribeAnalysis,
  waitForReport,
} from "./api";
import { AgentTimeline } from "./components/AgentTimeline";
import { ChangeTable } from "./components/ChangeTable";
import { ControlPanel } from "./components/ControlPanel";
import { FindingsPanel } from "./components/FindingsPanel";
import { ImpactPanel } from "./components/ImpactPanel";
import { ReplayPanel } from "./components/ReplayPanel";
import { VerdictHero } from "./components/VerdictHero";
import type { AgentEvent, AnalysisReport, Catalog } from "./types";

type Status = "IDLE" | "RUNNING" | "DONE" | "FAILED";

export default function App() {
  const [catalog, setCatalog] = useState<Catalog | null>(null);
  const [fromVersion, setFromVersion] = useState("v2.7.0");
  const [toVersion, setToVersion] = useState("v2.8.0");
  const [status, setStatus] = useState<Status>("IDLE");
  const [events, setEvents] = useState<AgentEvent[]>([]);
  const [report, setReport] = useState<AnalysisReport | null>(null);
  const [error, setError] = useState("");
  const unsubscribeRef = useRef<(() => void) | null>(null);
  const autostartedRef = useRef(false);

  useEffect(() => {
    getCatalog()
      .then((data) => {
        setCatalog(data);
        const service = data.services[0];
        if (service) {
          setFromVersion(service.defaultFrom);
          setToVersion(service.defaultTo);
        }
      })
      .catch((cause: Error) => setError(cause.message));
  }, []);

  useEffect(() => () => unsubscribeRef.current?.(), []);

  const run = useCallback(
    async (nextFrom: string, nextTo: string) => {
      if (!catalog) {
        return;
      }
      if (nextFrom === nextTo) {
        setError("基准版本与目标版本不能相同");
        return;
      }
      const service = catalog.services[0];
      if (!service) {
        return;
      }

      unsubscribeRef.current?.();
      setStatus("RUNNING");
      setEvents([]);
      setReport(null);
      setError("");

      try {
        const started = await startAnalysis(service.id, nextFrom, nextTo);
        unsubscribeRef.current = subscribeAnalysis(
          started.id,
          (event) => setEvents((previous) => [...previous, event]),
          async () => {
            try {
              const result = await waitForReport(started.id);
              setReport(result);
              setStatus("DONE");
            } catch (cause) {
              setError((cause as Error).message);
              setStatus("FAILED");
            }
          },
          async (message) => {
            setError(message);
            try {
              const result = await waitForReport(started.id);
              setReport(result);
              setStatus("DONE");
              setError("");
            } catch (cause) {
              setError((cause as Error).message);
              setStatus("FAILED");
            }
          },
        );
      } catch (cause) {
        setError((cause as Error).message);
        setStatus("FAILED");
      }
    },
    [catalog],
  );

  useEffect(() => {
    if (!catalog || autostartedRef.current) {
      return;
    }
    if (new URLSearchParams(window.location.search).has("autostart")) {
      autostartedRef.current = true;
      const service = catalog.services[0];
      if (service) {
        void run(service.defaultFrom, service.defaultTo);
      }
    }
  }, [catalog, run]);

  const running = status === "RUNNING";

  return (
    <div className="app">
      <header className="topbar">
        <div className="brand">
          <span className="logo">CG</span>
          <div className="brand-text">
            <strong>ContractGuard</strong>
            <span>接口契约变更守卫</span>
          </div>
        </div>
        <div className="top-actions">
          <span className="tech-stack">
            Spring Boot 3 · Spring Cloud Gateway · React 18
          </span>
          <a
            className="github-link"
            href="https://github.com/zhoubiao188/contract-guard"
            target="_blank"
            rel="noreferrer"
          >
            GitHub ↗
          </a>
        </div>
      </header>

      <main>
        <section className="hero">
          <div className="hero-copy">
            <div className="eyebrow">
              <span className="eyebrow-dot" />
              AI AGENT · RELEASE GATE
            </div>
            <h1>
              发布前，先把
              <br />
              「接口改坏了」拦下来
            </h1>
            <p>
              规则引擎负责判定，Agent 负责解释。破坏性变更、下游影响面、真实流量回放，
              一条可回放的时间线全部说清楚。
            </p>
            <div className="hero-chips">
              <span>OpenAPI AST Diff</span>
              <span>消费图影响面</span>
              <span>网关流量回放</span>
              <span>策略一票否决</span>
            </div>
          </div>

          <ControlPanel
            catalog={catalog}
            fromVersion={fromVersion}
            toVersion={toVersion}
            running={running}
            onFromChange={setFromVersion}
            onToChange={setToVersion}
            onSwap={() => {
              setFromVersion(toVersion);
              setToVersion(fromVersion);
            }}
            onRun={() => void run(fromVersion, toVersion)}
          />
        </section>

        {error && (
          <div className="error-banner">
            <strong>分析未完成</strong>
            <span>{error}</span>
          </div>
        )}

        {report && <VerdictHero report={report} />}

        <div className="grid-main">
          {report ? (
            <ChangeTable report={report} />
          ) : (
            <section className="card placeholder-card">
              <div className="placeholder-head">
                <span className={`status-dot ${running ? "running" : ""}`} />
                <div>
                  <h2>{running ? "正在比对两个契约版本" : "等待一次契约体检"}</h2>
                  <p>
                    {running
                      ? "解析 OpenAPI → 规则 diff → 查消费图 → 回放网关样本 → 策略门禁"
                      : "选择版本后点击「开始契约体检」，10 秒内给出可追溯的发布结论。"}
                  </p>
                </div>
              </div>
              <div className="skeleton">
                <span />
                <span />
                <span />
                <span />
              </div>
            </section>
          )}

          <AgentTimeline events={events} running={running} />
        </div>

        {report && (
          <>
            <div className="grid-two">
              <ImpactPanel impact={report.impact} />
              <ReplayPanel replay={report.replay} />
            </div>
            <FindingsPanel report={report} />
          </>
        )}
      </main>

      <footer className="footer">
        <span>规则引擎一票否决 · 模型只负责解释与迁移建议</span>
        <span>Demo 数据全部本地可复现，无需 API Key</span>
      </footer>
    </div>
  );
}
