import type {
  AgentEvent,
  AnalysisReport,
  AnalysisStart,
  Catalog,
  RunningAnalysis,
} from "./types";

export async function getCatalog(): Promise<Catalog> {
  const response = await fetch("/api/catalog");
  if (!response.ok) {
    throw new Error(`加载目录失败: ${response.status}`);
  }
  return response.json();
}

export async function startAnalysis(
  serviceId: string,
  fromVersion: string,
  toVersion: string,
): Promise<AnalysisStart> {
  const response = await fetch("/api/analyses", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ serviceId, fromVersion, toVersion }),
  });
  if (!response.ok) {
    const body = await response.json().catch(() => ({}));
    throw new Error(body.message ?? `启动分析失败: ${response.status}`);
  }
  return response.json();
}

export async function getAnalysis(
  id: string,
): Promise<AnalysisReport | RunningAnalysis> {
  const response = await fetch(`/api/analyses/${id}`);
  if (!response.ok) {
    throw new Error(`读取分析结果失败: ${response.status}`);
  }
  return response.json();
}

export function subscribeAnalysis(
  id: string,
  onEvent: (event: AgentEvent) => void,
  onDone: () => void,
  onError: (message: string) => void,
): () => void {
  const source = new EventSource(`/api/analyses/${id}/events`);
  let finished = false;

  source.addEventListener("agent-event", (raw) => {
    const message = raw as MessageEvent<string>;
    try {
      onEvent(JSON.parse(message.data) as AgentEvent);
    } catch {
      // 忽略无法解析的单条事件
    }
  });

  source.addEventListener("done", () => {
    finished = true;
    source.close();
    onDone();
  });

  source.onerror = () => {
    if (finished) {
      return;
    }
    source.close();
    onError("SSE 连接中断，已切换为结果轮询");
  };

  return () => {
    finished = true;
    source.close();
  };
}

export async function waitForReport(
  id: string,
  timeoutMs = 15000,
): Promise<AnalysisReport> {
  const startedAt = Date.now();
  while (Date.now() - startedAt < timeoutMs) {
    const result = await getAnalysis(id);
    if ("verdict" in result) {
      return result;
    }
    await new Promise((resolve) => window.setTimeout(resolve, 350));
  }
  throw new Error("等待分析结果超时");
}
