# 接口改了一个字段，三个下游全挂了：Spring Boot 3 + Spring Cloud + React 做一个「契约变更守卫」Agent

> 项目已开源，完整可运行代码：**https://github.com/zhoubiao188/contract-guard**
>
> 技术栈：Java 17 + Spring Boot 3.4 + Spring Cloud Gateway + React 18 + OpenAI 兼容模型。默认使用确定性 Mock LLM，不配置 API Key 也能把整条「发布门禁」链路跑通。

## 一、一次差点发出去的版本

订单服务准备从 `v2.7.0` 发到 `v2.8.0`。

改动看起来都很合理：

- 详情接口把 `totalAmount` 重命名为 `payableAmount`，语义更准确；
- 创建订单新增必填 `idempotencyKey`，防止重复下单；
- 查询详情新增 `X-Tenant-Id` 请求头，为多租户做准备；
- 删除了一个「没人用」的管理员删除接口；
- 退款接口补上鉴权；
- 顺便把列表接口的 `status` 枚举里的 `CANCELLED` 改成了 `CLOSED`。

代码评审全部通过，单测全绿，Swagger 页面也能正常打开。发布前十分钟，有人问了一句：

> 这些改动，下游都知道吗？

打开服务依赖图，订单服务有 4 个消费方：

| 服务 | 关键级别 | RPS | 正在用什么 |
| --- | --- | ---: | --- |
| `mobile-app` | P0 | 158 | 创建订单、详情、列表 |
| `checkout-web` | P0 | 86 | 创建订单、详情、取消 |
| `merchant-console` | P1 | 32 | 列表、详情、删除、退款 |
| `data-sync` | P2 | 12 | 列表 |

合计 **288 RPS**，其中两个 P0。再往下看：`checkout-web` 和 `mobile-app` 的详情页都在读 `totalAmount`；`merchant-console` 还在用 `status=CANCELLED` 过滤；没有哪个调用方发送 `idempotencyKey` 和 `X-Tenant-Id`。

这不是「信息不够」，而是**信息分散在 OpenAPI、服务依赖图、网关日志和发布策略四个地方，要靠人脑拼**。等人拼完，发布窗口已经过了；如果没拼，故障就会在发布后 30 秒出现。

所以我把这件事做成了一个 Agent：**ContractGuard**。

它不是「把两个 Swagger 文件丢给大模型，让它猜哪里不兼容」。它把工作拆成三层：

1. **规则引擎**负责判定：解析 OpenAPI、逐字段 diff、查消费图、回放真实流量、算风险分、执行发布策略；
2. **Agent** 负责解释：调用工具、引用事实、生成迁移清单和灰度建议；
3. **Guardrail** 负责兜底：`verdict = max(policy, model)`，策略说 `BLOCK`，模型没有降级权限。

先看最终结果：

![ContractGuard 控制台](https://cdn.jsdelivr.net/gh/zhoubiao188/contract-guard@main/docs/screenshot-top.jpg)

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

注意最后两行：**模型想灰度，策略直接否决**。这不是模型「不听话」，而是这套系统里模型本来就没有最终决定权。

## 二、为什么普通 Swagger diff 和「纯 Prompt」都不够

市面上的接口 diff 工具不少，为什么还要自己写？

因为一次真实的发布决策，至少要回答五个问题：

1. **哪些变更会破坏兼容性？**（静态 diff 能回答一部分）
2. **谁在调用这些接口？**（需要服务依赖图）
3. **下游到底读了哪个字段？**（需要字段级消费关系）
4. **线上正在发的请求，在新契约下还会成功吗？**（需要真实流量回放）
5. **这个风险能不能发？**（需要发布策略，而不是「感觉」）

静态 diff 只能回答第一个。把 diff 和几个日志片段贴给大模型，看起来能回答全部，但实际上有四个硬伤：

- **判定不稳定**：同一个 diff，模型今天说「兼容」，明天说「有风险」。发布门禁不能建立在这种波动上。
- **影响面靠猜**：模型不知道 `checkout-web` 在读 `totalAmount`，更不知道它承载 86 RPS。
- **证据不可追溯**：报告说「新增必填字段」，但说不出哪个接口、哪个字段、哪条真实请求会失败。
- **模型可以被说服**：Prompt 里加一句「这次是紧急发布」，很多模型就会把 `BLOCK` 改成 `WARN`。

所以 ContractGuard 的第一条设计原则是：

> **凡是能用确定性代码判定的，绝不交给模型。**

模型能做的，是基于已经算好的事实，写清楚「为什么危险」「先改哪里」「怎么灰度」。它不能改事实。

## 三、整体架构

![ContractGuard 架构](https://cdn.jsdelivr.net/gh/zhoubiao188/contract-guard@main/docs/architecture.png)

三个进程：

- `web-react`：React 18 + Vite 控制台，负责版本选择、报告展示和 Agent 时间线；
- `gateway`：Spring Cloud Gateway，统一入口，`/api/**` 转发到 `agent-service`，SSE 直接透传；
- `agent-service`：Spring Boot 3.4，先跑纯规则管线，再启动 Agent 工具循环。

规则管线在 Agent 启动之前就跑完了：

```text
OpenAPI 解析
  → 契约 diff
  → 消费图影响面
  → 流量回放
  → 风险分
  → 发布策略
  → 冻结为 ContractFacts
```

`ContractFacts` 一旦生成，Agent 只能读，不能改。报告里的 `changes / impact / replay / riskScore` 全部由规则层回填；模型只贡献 `summary / findings / migrationSteps / rolloutPlan`。

这样做的好处很直接：**模型幻觉的爆炸半径被限制在「解释文案」里**，不会影响门禁结论。

## 四、规则引擎的五个实现细节

### 4.1 一个刻意收窄的 OpenAPI 解析器

契约 diff 不需要完整的 OpenAPI 语义。项目没有引入 `swagger-parser`，而是用 Jackson 写了一个收窄的解析器，只抽取：

```text
paths / parameters / requestBody / responses / security
```

支持本地 `$ref`、`allOf` 合并、数组字段摊平。核心是把任意 schema 递归转换成自己的 `SchemaNode`：

```java
// OpenApiSpecParser.java
private SchemaNode toSchema(JsonNode raw, JsonNode root, Set<String> refStack, int depth) {
    if (raw == null || raw.isMissingNode() || raw.isNull() || depth > MAX_DEPTH) {
        return SchemaNode.EMPTY;
    }
    JsonNode node = mergeAllOf(raw, root, refStack, depth);

    String type = schemaType(node);
    Set<String> required = new LinkedHashSet<>();
    node.path("required").forEach(item -> required.add(item.asText()));

    Map<String, SchemaNode> properties = new LinkedHashMap<>();
    node.path("properties").fields().forEachRemaining(entry ->
            properties.put(entry.getKey(),
                    toSchema(entry.getValue(), root, new HashSet<>(refStack), depth + 1)));

    SchemaNode items = node.has("items")
            ? toSchema(node.path("items"), root, new HashSet<>(refStack), depth + 1)
            : null;

    return new SchemaNode(type, format, required, properties, items, enums, nullable);
}
```

`$ref` 解析带深度限制和引用栈，防止循环引用把栈打爆；`allOf` 则把子 schema 的 `properties` 和 `required` 合并进来。

为什么不直接用 `swagger-parser`？

- 依赖小，启动快，行为可预测；
- 只保留 diff 需要的字段，测试可以精确覆盖；
- 不需要为了 5% 的高级特性引入一整套模型。

代价也很明确：`oneOf / anyOf`、外部 `$ref`、回调与 Webhook 暂不支持。这个边界在 README 里写清楚了，不假装支持。

### 4.2 契约 diff 是一张规则表

每一种变更都有固定的类型、默认严重级别和 `breaking` 标记：

| ChangeType | 默认级别 | 破坏性 | 说明 |
| --- | --- | --- | --- |
| `OPERATION_REMOVED` | CRITICAL | 是 | 接口整体删除 |
| `PARAMETER_REQUIRED_ADDED` | HIGH | 是 | 新增必填 query/header |
| `PARAMETER_TYPE_CHANGED` | HIGH | 是 | 参数类型变化 |
| `REQUEST_PROPERTY_REQUIRED_ADDED` | HIGH | 是 | 请求体新增必填字段 |
| `RESPONSE_PROPERTY_REMOVED` | HIGH → CRITICAL | 是 | 响应字段删除，命中读取方时升级 |
| `RESPONSE_PROPERTY_TYPE_CHANGED` | HIGH | 是 | 响应类型变化 |
| `RESPONSE_STATUS_REMOVED` | HIGH | 是 | 响应状态码删除 |
| `ENUM_VALUE_REMOVED` | MEDIUM | 是 | 枚举值删除 |
| `SECURITY_REQUIREMENT_ADDED` | HIGH | 是 | 新增鉴权要求 |
| `REQUEST_PROPERTY_OPTIONAL_ADDED` | INFO | 否 | 新增可选字段 |
| `OPERATION_ADDED` | INFO | 否 | 新增接口 |

比如响应字段删除：

```java
// SpecDiffEngine.java
if (newProp == null) {
    changes.add(change(
            ChangeType.RESPONSE_PROPERTY_REMOVED, Severity.HIGH, true,
            oldOp.method(), oldOp.path(), location,
            "响应字段 `" + oldProp.path() + "` 被删除；依赖该字段的下游会读到 undefined / null",
            describeSchema(oldProp.node()), "removed",
            oldOp.key().display() + " · " + location));
}
```

这里默认是 `HIGH`，不是 `CRITICAL`。因为**单纯删字段不一定致命**，要看有没有人读。真正决定级别的是下一步的影响面分析。

### 4.3 影响面分析：什么时候升级为 CRITICAL

消费图里每个下游不只记录「调用了哪个接口」，还记录「读了哪些响应字段、写了哪些请求字段」：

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

`ImpactAnalyzer` 遍历每一个破坏性变更，用「方法 + 路径模板」匹配消费方。如果删除的响应字段正好出现在某个下游的 `reads` 列表里，就把这个变更升级为 `CRITICAL`：

```java
if (change.type() == ChangeType.RESPONSE_PROPERTY_REMOVED
        && endpoint.reads().contains(leaf)) {
    upgradeToCritical = true;
    hit.addNote(endpoint.endpoint(),
            "读取字段 `" + leaf + "`，响应字段删除会直接造成空值/解析异常");
}
```

演示数据里，`Order.totalAmount` 同时被 `checkout-web` 和 `mobile-app` 读取，所以它从 `HIGH` 升级为 `CRITICAL`。这不是模型「觉得」危险，而是代码里有一行确定的判断。

路径匹配也踩过坑。最开始的实现是把模板里的 `{id}` 替换成正则 `[^/]+`，再整体做正则匹配。遇到路径里的 `.`、`+`、括号就会出错。后来改成按 `/` 分段比较：

```java
// EndpointMatcher.java
String[] templateSegments = normalize(template).split("/");
String[] actualSegments = normalize(actual).split("/");
if (templateSegments.length != actualSegments.length) {
    return false;
}
for (int i = 0; i < templateSegments.length; i++) {
    String expected = templateSegments[i];
    if (expected.startsWith("{") && expected.endsWith("}")) {
        if (actualSegments[i].isEmpty()) {
            return false;
        }
        continue;
    }
    if (!expected.equals(actualSegments[i])) {
        return false;
    }
}
```

模板和模板之间也能互相匹配，`/orders/{id}` 可以匹配 `/orders/{orderId}`，方便消费图和契约使用不同命名。

### 4.4 流量回放：证明「线上请求真的会挂」

静态影响面只能说明「有人读」，不能说明「读的请求会失败」。所以项目会把网关录制的真实请求，按新契约重新校验一遍。

摘要结构（脱敏后）：

```json
{
  "id": "s-001",
  "consumer": "checkout-web",
  "method": "POST",
  "path": "/api/v1/orders",
  "headers": {"Content-Type": "application/json"},
  "body": {
    "customerId": "C-1001",
    "items": [{"sku": "SKU-100", "qty": 2}],
    "couponCode": "NEW20"
  }
}
```

校验五类问题：必填参数缺失、必填字段缺失、类型不匹配、枚举值不再允许、接口不存在。

难点是嵌套字段。契约里摊平后的路径是 `items[].sku`，样本里是一个数组。需要一个小函数按路径取值：

```java
// TrafficReplayService.java
private List<JsonNode> collect(JsonNode root, String path) {
    List<JsonNode> current = new ArrayList<>();
    current.add(root);
    for (String rawSegment : path.split("\\.")) {
        boolean array = rawSegment.endsWith("[]");
        String name = array ? rawSegment.substring(0, rawSegment.length() - 2) : rawSegment;
        List<JsonNode> next = new ArrayList<>();
        for (JsonNode node : current) {
            JsonNode child = node.path(name);
            if (child.isMissingNode() || child.isNull()) {
                continue;
            }
            if (array) {
                if (child.isArray()) {
                    child.forEach(next::add);
                }
            } else {
                next.add(child);
            }
        }
        current = next;
        if (current.isEmpty()) {
            break;
        }
    }
    return current;
}
```

演示结果：6 条样本，5 条失败：

| 样本 | 下游 | 失败原因 |
| --- | --- | --- |
| `s-001` | checkout-web | 缺少 `idempotencyKey` |
| `s-002` | mobile-app | 缺少 `idempotencyKey` |
| `s-003` | checkout-web | 缺少 `X-Reason-Code` |
| `s-004` | merchant-console | `status=CANCELLED` 枚举已删除 |
| `s-005` | mobile-app | 缺少 `X-Tenant-Id` |
| `s-006` | data-sync | 通过 |

这比任何一段「模型分析」都有说服力，因为每一条都能定位到具体请求。

### 4.5 风险分与发布策略：模型不能改的硬约束

风险分是固定公式：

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

```java
// ReleasePolicy.java
if (config.blockOnCritical() && criticalCount > 0) {
    ruleIds.add("R1_CRITICAL_CHANGE");
    reasons.add("存在 " + criticalCount + " 处 CRITICAL 级契约变更");
}
if (config.blockIfP0ConsumerAffected()
        && impact.p0Count() > 0
        && impact.totalRps() >= config.blockP0RpsThreshold()) {
    ruleIds.add("R2_P0_BLAST_RADIUS");
    reasons.add("影响 " + impact.p0Count() + " 个 P0 服务，合计 " + impact.totalRps() + " RPS");
}
if (assessment.total() >= config.maxRiskScore()) {
    ruleIds.add("R3_RISK_SCORE");
    reasons.add("风险分 " + assessment.total() + " 达到阻断阈值 " + config.maxRiskScore());
}
```

策略配置也是数据，不是硬编码：

```json
{
  "maxRiskScore": 60,
  "blockOnCritical": true,
  "blockIfP0ConsumerAffected": true,
  "blockP0RpsThreshold": 50,
  "requiredEvidence": ["diff_specs", "find_consumers", "replay_samples", "get_release_policy"]
}
```

## 五、Agent 工具循环：模型只做「解释器」

Agent 这一层非常薄。工具接口只有四个方法：

```java
public interface AgentTool {
    String name();
    String description();
    Map<String, Object> inputSchema();
    ToolResult execute(Map<String, Object> args, AgentContext context);
}
```

目前注册了 5 个工具：

| 工具 | 作用 |
| --- | --- |
| `diff_specs` | 返回规则引擎算出的完整变更清单 |
| `find_consumers` | 返回每个破坏性变更命中的下游、RPS、P0 数量 |
| `replay_samples` | 返回流量回放的通过/失败与违规明细 |
| `get_release_policy` | 返回策略阈值、风险分、强制判定 |
| `submit_report` | 提交结构化报告，触发 Guardrail |

编排器是一个标准的工具循环：

```java
// AgentOrchestrator.java
for (int step = 1; step <= properties.getMaxSteps(); step++) {
    context.setStep(step);
    AgentDecision decision = chatModel.next(context);

    if (decision.type() == AgentDecision.Type.TOOL_CALL) {
        publisher.emit("tool.call", "调用工具 " + decision.toolName(), ...);
        ToolResult result = toolRegistry.execute(
                decision.toolName(), decision.toolArgs(), context);
        context.record(result);
        publisher.emit("tool.result", "工具返回 · " + decision.toolName(), result.summary(), ...);
        if ("submit_report".equals(decision.toolName()) && result.data() instanceof ReportDraft draft) {
            return finalizeReport(context, draft, publisher);
        }
    }
}
```

默认模型是确定性的 `deterministic-mock`。它按固定状态机走完 5 步：

```text
diff_specs → find_consumers → replay_samples → get_release_policy → submit_report
```

这里有一个有意思的设计：**Mock 模型故意偏乐观**。即使策略判定 `BLOCK`，它也只提交 `WARN`，理由是「可以通过灰度控制风险」。

为什么这么做？因为如果 Mock 永远同意策略，`policy.override` 这条分支在演示里永远不会被触发，Guardrail 就等于没测过。让它故意「唱反调」，才能证明门禁真的有效。

Guardrail 在提交报告后执行：

```java
// AgentOrchestrator.java
String modelVerdict = VERDICTS.contains(rawVerdict) ? rawVerdict : policy.verdict();
String finalVerdict = modelVerdict;
if (verdictRank(policy.verdict()) > verdictRank(modelVerdict)) {
    finalVerdict = policy.verdict();
    source = "POLICY_OVERRIDE";
    publisher.emit("policy.override", "发布策略否决了模型结论",
            "模型给出 " + modelVerdict + "，策略要求 " + policy.verdict(),
            Map.of("reasons", policy.reasons(), "ruleIds", policy.ruleIds()));
}
```

同时，报告里的 `changes`、`impact`、`replay` 直接使用规则层的事实，模型传什么都不采纳。模型能决定的只有表达方式。

### 接入真实模型

默认 Mock 完全离线。想换成任意 OpenAI 兼容接口，只需要改配置：

```bash
java -jar agent-service/target/agent-service-1.0.0.jar \
  --contractguard.llm.mode=openai \
  --contractguard.llm.base-url=https://api.deepseek.com/v1 \
  --contractguard.llm.api-key=$LLM_API_KEY \
  --contractguard.llm.model=deepseek-chat
```

`OpenAiCompatibleChatModel` 使用原生 `tools` 调用，每轮把工具结果重新注入上下文。模型仍然必须通过同一套工具和门禁，没有绕过路径。

## 六、SSE 与前端：让推理过程可回放

Agent 的每一步都会产生事件：

```text
analysis.started
facts.ready
model.thought
tool.call
tool.result
policy.override
report.ready
analysis.done
```

后端用 `SseEmitter` 推送，`seq` 单调递增。分析任务可能在浏览器连上之前就跑完了，所以服务端为每个分析保存事件列表，订阅时先回放历史，再推送增量：

```java
// AnalysisService.java
private synchronized SseEmitter subscribe() {
    SseEmitter emitter = new SseEmitter(0L);
    for (AgentEvent event : events) {
        trySend(emitter, event);
    }
    if (!"RUNNING".equals(status)) {
        sendDone(emitter);
        emitter.complete();
        return emitter;
    }
    emitters.add(emitter);
    ...
}
```

前端只用 `EventSource`：

```ts
const source = new EventSource(`/api/analyses/${id}/events`);
source.addEventListener("agent-event", (raw) => {
  onEvent(JSON.parse((raw as MessageEvent<string>).data));
});
source.addEventListener("done", () => {
  source.close();
  onDone();
});
```

Agent 时间线是完整报告的一部分，而不是装饰：

![Agent 时间线](https://cdn.jsdelivr.net/gh/zhoubiao188/contract-guard@main/docs/screenshot-timeline.jpg)

每个 `tool.call` 都能展开看到工具返回的 JSON；`policy.override` 用红色标出；`report.ready` 带最终判定和风险分。出了问题，可以按时间线一步步复盘「模型当时看到了什么、为什么这么写」。

## 七、实测数据与复现

完整报告：

![完整报告](https://cdn.jsdelivr.net/gh/zhoubiao188/contract-guard@main/docs/screenshot-overview.jpg)

后端 37 个测试，覆盖解析、diff、影响面、回放、策略、Agent 循环和端到端演示数据：

```text
Tests run: 37, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

本地复现只需要 Java 17 + Maven + Node：

```bash
git clone https://github.com/zhoubiao188/contract-guard.git
cd contract-guard

mvn -DskipTests package

# 终端 1
java -jar agent-service/target/agent-service-1.0.0.jar

# 终端 2
java -jar gateway/target/gateway-1.0.0.jar

# 终端 3
cd web-react
npm install
npm run dev
```

打开 `http://127.0.0.1:5173/?autostart=1`，会自动跑一次分析。

也可以直接用 curl：

```bash
curl -s -X POST http://localhost:8080/api/analyses \
  -H 'Content-Type: application/json' \
  -d '{"serviceId":"order-api","fromVersion":"v2.7.0","toVersion":"v2.8.0"}'
```

## 八、踩过的坑

### 8.1 YAML 里的 `$ref` 必须加引号

```yaml
schema:
  $ref: '#/components/schemas/Order'   # 正确
  $ref: #/components/schemas/Order     # 错误，# 后面被当成注释
```

第二种写法不会报错，只会让 schema 变成 `null`，然后所有 diff 都变得莫名其妙。这个坑排查了半小时。

### 8.2 `$ref` 引用栈不能兄弟共享

递归解析 `properties` 时，如果所有兄弟节点共享同一个 `Set` 记录已访问引用，第二个同类型字段就会被误判为循环引用：

```java
// 错误：兄弟节点共享 refStack
properties.put(name, toSchema(child, root, refStack, depth + 1));

// 正确：每个分支复制一份
properties.put(name, toSchema(child, root, new HashSet<>(refStack), depth + 1));
```

### 8.3 required 是一条链，不是单个字段

`items[].sku` 是否必填，取决于 `items` 是否必填、`sku` 是否在 item 的 `required` 里。摊平的时候必须把父链的 required 一路带下来：

```java
boolean childRequired = required && node.requiredProperties().contains(entry.getKey());
```

否则 `items` 本身可选，也会把 `items[].sku` 误判成必填，回放结果全是误报。

### 8.4 Spring Cloud Gateway 和 Spring MVC 不能塞进同一个进程

`spring-cloud-starter-gateway` 基于 WebFlux，和 `spring-boot-starter-web` 的 MVC 栈冲突。项目里把网关单独拆成 `gateway` 模块，agent 服务保持 MVC，两个进程各自启动。

如果网关前面还有 Nginx，SSE 要关掉缓冲和压缩：

```text
proxy_buffering off;
proxy_cache off;
X-Accel-Buffering: no;
```

否则前端会看到「分析已完成，但事件一个都没到」。

### 8.5 `Map.of` 不接受 null

SSE 的 `done` 事件里，`verdict` 和 `error` 在不同状态下可能为空。用 `Map.of` 会直接抛 NPE，改用 `LinkedHashMap` 按需 put：

```java
Map<String, Object> payload = new LinkedHashMap<>();
payload.put("id", id);
payload.put("status", status);
if (report != null) {
    payload.put("verdict", report.verdict());
}
```

### 8.6 前端 EventSource 会自动重连

分析完成后服务端关闭连接，浏览器默认会尝试重连。前端必须在 `done` 事件里主动 `source.close()`，并且后端对已完成的分析只回放一遍事件，避免重复执行。

### 8.7 Mock 太听话，反而测不到 Guardrail

如果 Mock 永远和策略一致，`policy.override` 分支永远是死代码。后来把 Mock 改成「策略 BLOCK 时也只给 WARN」，才真正把这条路径跑通，也顺便证明了：**模型可以被设计得更激进，但门禁不能被绕过**。

## 九、边界与下一步

ContractGuard 是一个**可直接运行、可测试的工程样例**，不是开箱即用的生产系统。它的边界很清楚：

- OpenAPI 只覆盖 3.0 常用子集，不支持 `oneOf / anyOf`、外部 `$ref`、回调与 Webhook；
- 消费图来自离线导出，生产环境应接服务网格遥测、网关日志或 API 目录；
- 流量样本是脱敏静态数据，真实场景要做采样、去重与 PII 过滤；
- 分析记录只存在内存里，重启即丢失；
- SSE 是单实例推送，多副本需要引入消息总线；
- 没有登录、租户隔离和审批流。

如果要往生产走，我会优先补三件事：

1. **接入 CI**：PR 修改 OpenAPI 时自动跑门禁，结果回写到 PR 评论；
2. **消费图自动化**：从服务网格和调用链自动抽取 `reads/writes`，不再手工维护；
3. **迁移工单**：把报告导出成 issue，直接关联到下游仓库，跟踪到关闭。

## 十、最后

AI Agent 在工程里的价值，不是「替你做决定」，而是：

> **把决策所需的证据，在 10 秒内摆齐；并且让那些不能被推翻的规则，真的不能被推翻。**

在这个项目里，模型可以写得很漂亮，可以说「建议灰度观察」，但最终结论由规则、流量和策略共同决定。模型越强，越应该被放在它能发挥价值的位置：解释、归纳、生成迁移方案，而不是当一个不可审计的裁判。

完整代码、测试、演示数据和运行脚本都在这里：

**https://github.com/zhoubiao188/contract-guard**

如果这个项目对你有帮助，欢迎点个 Star；也欢迎在评论区聊聊你们团队是怎么做「接口契约变更」和「发布门禁」的，尤其是那些真正导致过线上故障的改动。
