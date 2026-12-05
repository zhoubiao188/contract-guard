import type { Severity } from "./types";

export const SEVERITY_LABEL: Record<Severity, string> = {
  CRITICAL: "严重",
  HIGH: "高",
  MEDIUM: "中",
  LOW: "低",
  INFO: "提示",
};

export const SEVERITY_ORDER: Severity[] = ["CRITICAL", "HIGH", "MEDIUM", "LOW", "INFO"];

export const CHANGE_TYPE_LABEL: Record<string, string> = {
  OPERATION_REMOVED: "删除接口",
  OPERATION_ADDED: "新增接口",
  PARAMETER_REQUIRED_ADDED: "新增必填参数",
  PARAMETER_OPTIONAL_ADDED: "新增可选参数",
  PARAMETER_REMOVED: "删除参数",
  PARAMETER_TYPE_CHANGED: "参数类型变化",
  PARAMETER_REQUIRED_UPGRADED: "参数改为必填",
  REQUEST_BODY_REMOVED: "删除请求体定义",
  REQUEST_PROPERTY_REQUIRED_ADDED: "请求体新增必填字段",
  REQUEST_PROPERTY_OPTIONAL_ADDED: "请求体新增可选字段",
  REQUEST_PROPERTY_REMOVED: "请求体删除字段",
  REQUEST_PROPERTY_REQUIRED_UPGRADED: "请求体字段改为必填",
  REQUEST_PROPERTY_TYPE_CHANGED: "请求体字段类型变化",
  RESPONSE_PROPERTY_REMOVED: "响应字段删除",
  RESPONSE_PROPERTY_ADDED: "响应字段新增",
  RESPONSE_PROPERTY_TYPE_CHANGED: "响应字段类型变化",
  RESPONSE_STATUS_REMOVED: "响应状态码删除",
  ENUM_VALUE_REMOVED: "删除枚举值",
  SECURITY_REQUIREMENT_ADDED: "新增鉴权要求",
};

export const VERDICT_LABEL: Record<string, string> = {
  BLOCK: "阻断发布",
  WARN: "灰度观察",
  PASS: "允许发布",
};

export function changeTypeLabel(type: string): string {
  return CHANGE_TYPE_LABEL[type] ?? type;
}

export function severityClass(severity: Severity): string {
  return `sev sev-${severity.toLowerCase()}`;
}

export function verdictColor(verdict: string): string {
  if (verdict === "BLOCK") {
    return "#d92d20";
  }
  if (verdict === "WARN") {
    return "#dc6803";
  }
  return "#079455";
}

export function formatTime(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return "";
  }
  return date.toLocaleTimeString("zh-CN", { hour12: false });
}

export function timeMs(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return "";
  }
  return `${date.toLocaleTimeString("zh-CN", { hour12: false })}.${String(
    date.getMilliseconds(),
  ).padStart(3, "0")}`;
}
