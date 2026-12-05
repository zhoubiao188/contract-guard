export type Severity = "CRITICAL" | "HIGH" | "MEDIUM" | "LOW" | "INFO";

export interface VersionInfo {
  version: string;
  releasedAt: string;
  note: string;
}

export interface ServiceCatalog {
  id: string;
  name: string;
  description: string;
  versions: VersionInfo[];
  defaultFrom: string;
  defaultTo: string;
}

export interface Catalog {
  services: ServiceCatalog[];
  llmMode: string;
  model: string;
}

export interface ApiChange {
  id: string;
  type: string;
  severity: Severity;
  breaking: boolean;
  method: string;
  path: string;
  location: string;
  detail: string;
  oldValue?: string;
  newValue?: string;
  evidence: string;
}

export interface EndpointImpact {
  endpoint: string;
  changeIds: string[];
  notes: string[];
}

export interface ConsumerImpact {
  service: string;
  team: string;
  criticality: string;
  rps: number;
  owner: string;
  endpoints: EndpointImpact[];
}

export interface ImpactSummary {
  source: string;
  generatedAt: string;
  consumers: ConsumerImpact[];
  totalRps: number;
  p0Count: number;
  affectedEndpoints: number;
  notes: string[];
}

export interface ReplayViolation {
  sampleId: string;
  consumer: string;
  endpoint: string;
  kind: string;
  field: string;
  message: string;
}

export interface ReplaySummary {
  source: string;
  window: string;
  total: number;
  passed: number;
  failed: number;
  violations: ReplayViolation[];
}

export interface Finding {
  id: string;
  severity: Severity;
  title: string;
  detail: string;
  evidence: string[];
}

export interface PolicyDecision {
  verdict: string;
  reasons: string[];
  ruleIds: string[];
  riskScore: number;
}

export interface AnalysisReport {
  analysisId: string;
  service: string;
  serviceTitle: string;
  fromVersion: string;
  toVersion: string;
  verdict: "PASS" | "WARN" | "BLOCK";
  verdictSource: "MODEL" | "POLICY_OVERRIDE" | "POLICY_FALLBACK";
  riskScore: number;
  riskFormula: string;
  summary: string;
  changes: ApiChange[];
  impact: ImpactSummary;
  replay: ReplaySummary;
  policy: PolicyDecision;
  findings: Finding[];
  migrationSteps: string[];
  rolloutPlan: string[];
  model: string;
  generatedAt: string;
}

export interface AgentEvent {
  seq: number;
  at: string;
  type: string;
  title: string;
  detail: string;
  data?: Record<string, unknown>;
}

export interface AnalysisStart {
  id: string;
  status: string;
  eventsUrl: string;
}

export interface RunningAnalysis {
  id: string;
  status: string;
  createdAt: string;
  error?: string;
}
