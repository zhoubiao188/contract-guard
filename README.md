# ContractGuard

[![CI](https://github.com/zhoubiao188/contract-guard/actions/workflows/ci.yml/badge.svg)](https://github.com/zhoubiao188/contract-guard/actions/workflows/ci.yml)
![Java](https://img.shields.io/badge/Java-17-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.4.5-6DB33F?logo=springboot&logoColor=white)
![Spring Cloud](https://img.shields.io/badge/Spring%20Cloud-2024.0.1-6DB33F)
![React](https://img.shields.io/badge/React-18-61DAFB?logo=react&logoColor=111)
![License](https://img.shields.io/badge/License-MIT-blue)

> **发布前，先把「接口改坏了」拦下来。**
>
> 规则引擎负责判定，Agent 负责解释。破坏性变更、下游影响面、真实流量回放，一条可回放的时间线全部说清楚。

CSDN 实战文章：[接口改了一个字段，三个下游全挂了：Spring Boot 3 + Spring Cloud + React 做一个「契约变更守卫」Agent](https://blog.csdn.net/qwe86314/article/details/171900906)

![ContractGuard 控制台](docs/screenshot-top.jpg)

## 这不是「把 Swagger diff 贴给大模型」

接口契约变更的 Demo 很容易做：两个 OpenAPI 文件丢给模型，让它列一列「可能不兼容」的地方。但放到真实发布流程里，会立刻遇到四个问题：

1. **判定不稳定**：同一个 diff，模型今天说「兼容」，明天说「有风险」。
2. **影响面靠猜**：模型不知道 `checkout-web` 在读 `totalAmount`，也不知道这个服务承载 86 RPS。
3. **证据不可追溯**：报告说「新增必填字段」，但说不出是哪个接口、哪个字段、哪条真实请求会失败。
4. **模型可以被说服**：只要 Prompt 里写「这次是紧急发布」，模型就可能把 `BLOCK` 改成 `WARN`。

ContractGuard 的做法不是换一个更聪明的模型，而是把职责拆开：

- **规则引擎**：解析 OpenAPI、逐字段 diff、查消费图、回放真实请求、算风险分、执行发布策略。
- **Agent**：只负责调用工具、解释事实、生成迁移清单，不能改写判定。
- **Guardrail**：`verdict = max(policy, model)`。策略说 `BLOCK`，模型没有任何降级权限。

## 先看结果

演示场景是订单服务从 `v2.7.0` 升级到 `v2.8.0`。一次分析的真实输出：

| 指标 | 结果 |
| --- | ---: |
| 契约变更 | 10 处 |
| 破坏性变更 | 7 处（CRITICAL 2 / HIGH 4 / MEDIUM 1） |
| 影响下游 | 4 个服务 |
| 合计流量 | 288 RPS |
| P0 服务 | 2 个 |
| 流量回放 | 6 条样本，5 条失败 |
| 风险分 | 92 |
| 模型结论 | WARN |
| 最终判定 | **BLOCK（策略覆盖）** |

![完整报告](docs/screenshot-overview.jpg)

Agent 的完整执行轨迹在右侧时间线里：`diff_specs → find_consumers → replay_samples → get_release_policy → submit_report`，每一步都有工具返回和耗时，最后一条 `policy.override` 明确记录「模型给出 WARN，策略要求 BLOCK」。

![Agent 时间线](docs/screenshot-timeline.jpg)

## 架构

![架构图](docs/architecture.png)

技术栈：

- **后端**：Java 17、Spring Boot 3.4.5、Spring Cloud Gateway 2024.0.1
- **前端**：React 18、Vite 6、TypeScript
- **协议**：REST 启动分析，SSE 推送 Agent 事件
- **模型**：默认确定性 Mock，可选任意 OpenAI 兼容接口（OpenAI / DeepSeek / 通义 / vLLM）
- **数据**：全部随仓库提交，不依赖数据库、外部缓存或网络

## 五个关键设计

### 1. OpenAPI 子集解析，而不是全量实现

契约 diff 不需要完整的 OpenAPI 语义。项目用 Jackson 解析 YAML/JSON，只抽取 `paths / parameters / requestBody / responses / security`，支持本地 `$ref`、`allOf` 合并、数组字段摊平。

```java
// OpenApiSpecParser.java
SchemaNode items = node.has("items")
        ? toSchema(node.path("items"), root, refStack, depth + 1)
        : null;
```

这样做的好处是依赖少、行为可预测、测试容易覆盖。代价是暂时不支持 `oneOf / anyOf` 与外部 `$ref`，README 末尾会明确写边界。

### 2. 契约 diff 是规则表，不是 Prompt

每一种变更都有固定类型、默认严重级别和 `breaking` 标记：

| ChangeType | 默认级别 | 破坏性 | 说明 |
| --- | --- | --- | --- |
| `OPERATION_REMOVED` | CRITICAL | 是 | 接口整体删除 |
| `PARAMETER_REQUIRED_ADDED` | HIGH | 是 | 新增必填 query/header |
| `REQUEST_PROPERTY_REQUIRED_ADDED` | HIGH | 是 | 请求体新增必填字段 |
| `RESPONSE_PROPERTY_REMOVED` | HIGH → CRITICAL | 是 | 响应字段删除，命中读取方时升级 |
| `RESPONSE_PROPERTY_TYPE_CHANGED` | HIGH | 是 | 响应类型变化 |
| `ENUM_VALUE_REMOVED` | MEDIUM | 是 | 枚举值删除 |
| `SECURITY_REQUIREMENT_ADDED` | HIGH | 是 | 新增鉴权要求 |
| `REQUEST_PROPERTY_OPTIONAL_ADDED` | INFO | 否 | 新增可选字段 |
| `OPERATION_ADDED` | INFO | 否 | 新增接口 |

严重级别不是模型生成的，`ImpactAnalyzer` 只在一个条件下升级：**被删除的响应字段确实出现在某个下游的 `reads` 列表里**。这时 `HIGH` 变成 `CRITICAL`，因为线上会直接读到 `undefined`。

### 3. 影响面来自消费图，不靠模型联想

`consumers.json` 记录每个下游服务调用了哪些接口、读取了哪些响应字段、写入了哪些请求字段，以及 RPS 和关键级别：

```json
{
  "service": "checkout-web",
  "criticality": "P0",
  "rps": 86,
  "endpoints": [
    {
      "endpoint": "GET /api/v1/orders/{orderId}",
      "reads": ["orderId", "status", "totalAmount"]
    }
  ]
}
```

路径匹配支持模板：`/api/v1/orders/{orderId}` 可以匹配真实路径，也可以匹配另一个模板。最终聚合出「4 个下游 / 288 RPS / 2 个 P0 / 11 个受影响调用」。

### 4. 流量回放：用真实请求验证新契约

单元测试只能证明代码符合预期，不能证明**线上正在发的请求**在新契约下还能通过。项目从网关访问日志抽样 6 条请求，按新契约重新校验：

- 必填 header / query 是否缺失
- 请求体必填字段是否缺失
- 字段类型是否匹配
- 枚举值是否仍被允许
- 接口是否还存在

演示里 5 条样本失败，其中两条是缺少新的 `idempotencyKey`，一条缺少 `X-Tenant-Id`，一条仍在传被删除的 `CANCELLED`。

### 5. 风险分与策略门禁

风险分是固定公式，不让模型自由发挥：

```text
risk = min(100,
  CRITICAL×22 + HIGH×9 + MEDIUM×3 + LOW×1
  + min(15, totalRps / 30)
)
```

演示数据：`2×22 + 4×9 + 1×3 + 0 + min(15, 288/30) = 92`。

策略规则：

| 规则 | 条件 | 结果 |
| --- | --- | --- |
| R1 | 存在 CRITICAL 变更 | BLOCK |
| R2 | 命中 P0 且总 RPS ≥ 50 | BLOCK |
| R3 | 风险分 ≥ 60 | BLOCK |
| 兜底 | 存在 HIGH 但未触发阻断 | WARN |
| 兜底 | 无破坏性变更 | PASS |

Agent 提交报告后，编排器重新计算策略等级，并强制执行 `max(policy, model)`：

```java
if (verdictRank(policy.verdict()) > verdictRank(modelVerdict)) {
    finalVerdict = policy.verdict();
    source = "POLICY_OVERRIDE";
    publisher.emit("policy.override", "发布策略否决了模型结论", ...);
}
```

报告里的 `changes / impact / replay` 也会被规则层的事实回填，模型只能贡献 `summary / findings / migrationSteps / rolloutPlan`。

## 快速开始

要求：Java 17+、Maven 3.9+、Node 18+。

```bash
# 1. 构建后端
mvn -DskipTests package

# 2. 启动 agent-service（8081）
java -jar agent-service/target/agent-service-1.0.0.jar

# 3. 另开终端，启动网关（8080）
java -jar gateway/target/gateway-1.0.0.jar

# 4. 再开终端，启动前端（5173）
cd web-react
npm install
npm run dev
```

打开 <http://127.0.0.1:5173/>，点击「开始契约体检」。

想跳过点击，直接看结果：<http://127.0.0.1:5173/?autostart=1>。

也可以一键启动三个进程（需要先构建）：

```bash
./scripts/dev.sh
```

## 运行测试

```bash
mvn test
```

37 个测试，覆盖：

- OpenAPI 解析、`$ref`、`allOf`、path 级参数合并
- 9 类契约变更的识别与级别
- 路径模板匹配、影响面聚合、响应字段读取升级
- 流量回放的缺失字段、枚举、类型、未知接口
- 风险分封顶、策略 R1/R2/R3、PASS/WARN 分支
- Agent 工具循环、事件完整性与「策略覆盖模型」
- 演示数据端到端回归（10 变更 / 7 破坏性 / 288 RPS / 5 条回放失败 / 92 分）

## 接入真实模型

默认 `contractguard.llm.mode=mock`，完全离线。想换成真实模型：

```bash
export LLM_API_KEY=sk-xxx
java -jar agent-service/target/agent-service-1.0.0.jar \
  --contractguard.llm.mode=openai \
  --contractguard.llm.base-url=https://api.deepseek.com/v1 \
  --contractguard.llm.api-key=$LLM_API_KEY \
  --contractguard.llm.model=deepseek-chat
```

`OpenAiCompatibleChatModel` 使用原生 `tools` 调用，每轮把工具结果重新注入上下文。模型仍然必须走同一套工具与门禁，没有绕过路径。

## API

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/catalog` | 演示服务、版本、模型信息 |
| POST | `/api/analyses` | 启动分析，返回 `analysisId` |
| GET | `/api/analyses/{id}` | 查询状态或完整报告 |
| GET | `/api/analyses/{id}/events` | SSE 事件流（`agent-event` / `done`） |
| GET | `/api/analyses` | 最近的分析记录 |

```bash
curl -s -X POST http://localhost:8080/api/analyses \
  -H 'Content-Type: application/json' \
  -d '{"serviceId":"order-api","fromVersion":"v2.7.0","toVersion":"v2.8.0"}'
```

## 项目结构

```text
contract-guard/
├── agent-service/                 # Spring Boot 契约分析服务
│   └── src/main/java/com/contractguard/
│       ├── spec/                  # OpenAPI 子集解析
│       ├── diff/                  # 变更模型与规则引擎
│       ├── impact/                # 消费图与影响面
│       ├── replay/                # 流量回放
│       ├── policy/                # 风险分与发布策略
│       ├── agent/                 # 工具循环、Mock/OpenAI 模型、SSE 事件
│       ├── analysis/              # 编排、报告、异步任务
│       └── api/                   # REST 与 SSE
├── gateway/                       # Spring Cloud Gateway
├── web-react/                     # React + Vite 控制台
├── docs/                          # 架构图、截图、CSDN 文章
└── scripts/dev.sh
```

## 边界与下一步

这是一个**可直接运行、可测试的工程样例**，不是开箱即用的生产系统。已知边界：

- OpenAPI 只覆盖 3.0 常用子集，不支持 `oneOf / anyOf`、外部 `$ref`、回调与 Webhook。
- 消费图来自离线导出，生产环境应接服务网格遥测、网关日志或 API 目录。
- 流量样本是脱敏静态数据，真实场景要做采样、去重与 PII 过滤。
- 分析记录只存在内存里，重启即丢失。
- SSE 是单实例推送，多副本需要引入消息总线。
- 没有登录、租户隔离和审批流；接生产时这些都要补。

下一步我会优先做三件事：

1. 把分析接入 CI：PR 里修改 OpenAPI 时自动跑门禁，结果回写到 PR 评论。
2. 把消费图接到真实服务网格，按 `reads/writes` 自动生成，而不是手工维护。
3. 把报告导出成迁移工单，直接关联到下游仓库的 issue。

## License

[MIT](LICENSE)
