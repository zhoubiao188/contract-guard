package com.contractguard.diff;

import com.contractguard.spec.OperationKey;
import com.contractguard.spec.OperationSpec;
import com.contractguard.spec.ParamSpec;
import com.contractguard.spec.ParsedSpec;
import com.contractguard.spec.SchemaNode;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class SpecDiffEngine {

    private final SchemaFlattener flattener;

    public SpecDiffEngine(SchemaFlattener flattener) {
        this.flattener = flattener;
    }

    public DiffResult diff(ParsedSpec oldSpec, ParsedSpec newSpec) {
        List<ApiChange> changes = new ArrayList<>();

        for (Map.Entry<OperationKey, OperationSpec> entry : oldSpec.operations().entrySet()) {
            OperationSpec oldOp = entry.getValue();
            OperationSpec newOp = newSpec.operations().get(entry.getKey());
            if (newOp == null) {
                changes.add(change(
                        ChangeType.OPERATION_REMOVED, Severity.CRITICAL, true,
                        oldOp.method(), oldOp.path(), "operation",
                        "接口 `" + oldOp.key().display() + "` 已从新契约中删除，所有调用方都会失败",
                        "exists", "removed",
                        oldOp.key().display() + " · operation"));
                continue;
            }
            diffParameters(oldOp, newOp, changes);
            diffRequestBody(oldOp, newOp, changes);
            diffResponses(oldOp, newOp, changes);
            if (!oldOp.secured() && newOp.secured()) {
                changes.add(change(
                        ChangeType.SECURITY_REQUIREMENT_ADDED, Severity.HIGH, true,
                        oldOp.method(), oldOp.path(), "security",
                        "接口新增鉴权要求；未携带新 scope 的调用方会收到 401/403",
                        "public", "secured",
                        oldOp.key().display() + " · security"));
            }
        }

        for (Map.Entry<OperationKey, OperationSpec> entry : newSpec.operations().entrySet()) {
            if (oldSpec.operations().containsKey(entry.getKey())) {
                continue;
            }
            OperationSpec newOp = entry.getValue();
            changes.add(change(
                    ChangeType.OPERATION_ADDED, Severity.INFO, false,
                    newOp.method(), newOp.path(), "operation",
                    "新增接口 `" + newOp.key().display() + "`，对已有调用方无影响",
                    "absent", "exists",
                    newOp.key().display() + " · operation"));
        }

        return sortAndAssignIds(changes);
    }

    private void diffParameters(OperationSpec oldOp, OperationSpec newOp, List<ApiChange> changes) {
        Map<String, ParamSpec> oldParams = indexParameters(oldOp);
        Map<String, ParamSpec> newParams = indexParameters(newOp);

        for (Map.Entry<String, ParamSpec> entry : oldParams.entrySet()) {
            ParamSpec oldParam = entry.getValue();
            ParamSpec newParam = newParams.get(entry.getKey());
            String location = oldParam.display();

            if (newParam == null) {
                boolean pathParam = "path".equals(oldParam.in());
                changes.add(change(
                        ChangeType.PARAMETER_REMOVED,
                        pathParam ? Severity.HIGH : Severity.LOW,
                        pathParam,
                        oldOp.method(), oldOp.path(), location,
                        pathParam
                                ? "删除 path 参数 `" + oldParam.name() + "`，调用 URL 结构改变"
                                : "删除 " + oldParam.in() + " 参数 `" + oldParam.name()
                                  + "`；服务端将忽略老客户端继续传递的该参数",
                        describeParam(oldParam), "removed",
                        oldOp.key().display() + " · parameters." + location));
                continue;
            }

            if (!oldParam.required() && newParam.required()) {
                changes.add(change(
                        ChangeType.PARAMETER_REQUIRED_UPGRADED, Severity.HIGH, true,
                        oldOp.method(), oldOp.path(), location,
                        "参数 `" + oldParam.name() + "` 由可选改为必填，未传参的老客户端会收到 400",
                        "optional", "required",
                        oldOp.key().display() + " · parameters." + location));
            }
            if (typeChanged(oldParam.type(), newParam.type())) {
                changes.add(change(
                        ChangeType.PARAMETER_TYPE_CHANGED, Severity.HIGH, true,
                        oldOp.method(), oldOp.path(), location,
                        "参数 `" + oldParam.name() + "` 类型由 `" + oldParam.type() + "` 改为 `"
                                + newParam.type() + "`，老客户端的序列化格式不再兼容",
                        oldParam.type(), newParam.type(),
                        oldOp.key().display() + " · parameters." + location));
            }
            addEnumRemoval(oldOp, location, "参数 `" + oldParam.name() + "`",
                    oldParam.enumValues(), newParam.enumValues(), changes);
        }

        for (Map.Entry<String, ParamSpec> entry : newParams.entrySet()) {
            if (oldParams.containsKey(entry.getKey())) {
                continue;
            }
            ParamSpec newParam = entry.getValue();
            ChangeType type = newParam.required()
                    ? ChangeType.PARAMETER_REQUIRED_ADDED
                    : ChangeType.PARAMETER_OPTIONAL_ADDED;
            changes.add(change(
                    type,
                    newParam.required() ? Severity.HIGH : Severity.INFO,
                    newParam.required(),
                    oldOp.method(), oldOp.path(), newParam.display(),
                    newParam.required()
                            ? "新增必填 " + newParam.in() + " 参数 `" + newParam.name()
                              + "`；未携带该参数的老客户端会收到 400"
                            : "新增可选参数 `" + newParam.name() + "`，对老客户端无影响",
                    "absent", describeParam(newParam),
                    oldOp.key().display() + " · parameters." + newParam.display()));
        }
    }

    private void diffRequestBody(OperationSpec oldOp, OperationSpec newOp, List<ApiChange> changes) {
        SchemaNode oldBody = oldOp.requestBody();
        SchemaNode newBody = newOp.requestBody();

        if (oldBody != null && newBody == null) {
            changes.add(change(
                    ChangeType.REQUEST_BODY_REMOVED, Severity.HIGH, true,
                    oldOp.method(), oldOp.path(), "requestBody",
                    "请求体定义被删除；原本依赖请求体传参的调用方会失败",
                    "defined", "absent",
                    oldOp.key().display() + " · requestBody"));
            return;
        }
        if (newBody == null) {
            return;
        }

        Map<String, FlatProperty> oldProps = oldBody == null ? Map.of() : flattener.flatten(oldBody);
        Map<String, FlatProperty> newProps = flattener.flatten(newBody);

        for (Map.Entry<String, FlatProperty> entry : oldProps.entrySet()) {
            FlatProperty oldProp = entry.getValue();
            FlatProperty newProp = newProps.get(entry.getKey());
            if (newProp == null) {
                changes.add(change(
                        ChangeType.REQUEST_PROPERTY_REMOVED, Severity.LOW, false,
                        oldOp.method(), oldOp.path(), "request." + oldProp.path(),
                        "请求体删除字段 `" + oldProp.path() + "`；老客户端仍可发送，但服务端不再读取",
                        describeSchema(oldProp.node()), "removed",
                        oldOp.key().display() + " · request." + oldProp.path()));
                continue;
            }
            if (!oldProp.required() && newProp.required()) {
                changes.add(change(
                        ChangeType.REQUEST_PROPERTY_REQUIRED_UPGRADED, Severity.HIGH, true,
                        oldOp.method(), oldOp.path(), "request." + oldProp.path(),
                        "请求体字段 `" + oldProp.path() + "` 由可选改为必填",
                        "optional", "required",
                        oldOp.key().display() + " · request." + oldProp.path()));
            }
            if (typeChanged(oldProp.node().type(), newProp.node().type())) {
                changes.add(change(
                        ChangeType.REQUEST_PROPERTY_TYPE_CHANGED, Severity.HIGH, true,
                        oldOp.method(), oldOp.path(), "request." + oldProp.path(),
                        "请求体字段 `" + oldProp.path() + "` 类型由 `" + oldProp.node().type()
                                + "` 改为 `" + newProp.node().type() + "`",
                        oldProp.node().type(), newProp.node().type(),
                        oldOp.key().display() + " · request." + oldProp.path()));
            }
            addEnumRemoval(oldOp, "request." + oldProp.path(), "请求体字段 `" + oldProp.path() + "`",
                    oldProp.node().enumValues(), newProp.node().enumValues(), changes);
        }

        for (Map.Entry<String, FlatProperty> entry : newProps.entrySet()) {
            if (oldProps.containsKey(entry.getKey())) {
                continue;
            }
            FlatProperty newProp = entry.getValue();
            ChangeType type = newProp.required()
                    ? ChangeType.REQUEST_PROPERTY_REQUIRED_ADDED
                    : ChangeType.REQUEST_PROPERTY_OPTIONAL_ADDED;
            changes.add(change(
                    type,
                    newProp.required() ? Severity.HIGH : Severity.INFO,
                    newProp.required(),
                    oldOp.method(), oldOp.path(), "request." + newProp.path(),
                    newProp.required()
                            ? "请求体新增必填字段 `" + newProp.path()
                              + "`；未携带该字段的请求会被拒绝"
                            : "请求体新增可选字段 `" + newProp.path() + "`",
                    "absent", describeSchema(newProp.node()),
                    oldOp.key().display() + " · request." + newProp.path()));
        }
    }

    private void diffResponses(OperationSpec oldOp, OperationSpec newOp, List<ApiChange> changes) {
        for (Map.Entry<String, SchemaNode> entry : oldOp.responses().entrySet()) {
            String status = entry.getKey();
            SchemaNode newResponse = newOp.response(status);
            if (newResponse == null) {
                boolean clientError = status.startsWith("4");
                changes.add(change(
                        ChangeType.RESPONSE_STATUS_REMOVED,
                        clientError ? Severity.MEDIUM : Severity.HIGH,
                        true,
                        oldOp.method(), oldOp.path(), "responses." + status,
                        "响应状态码 `" + status + "` 被删除，依赖该分支的下游逻辑会失效",
                        status, "removed",
                        oldOp.key().display() + " · responses." + status));
                continue;
            }

            Map<String, FlatProperty> oldProps = flattener.flatten(entry.getValue());
            Map<String, FlatProperty> newProps = flattener.flatten(newResponse);

            for (Map.Entry<String, FlatProperty> propEntry : oldProps.entrySet()) {
                FlatProperty oldProp = propEntry.getValue();
                FlatProperty newProp = newProps.get(propEntry.getKey());
                String location = "responses." + status + "." + oldProp.path();
                if (newProp == null) {
                    changes.add(change(
                            ChangeType.RESPONSE_PROPERTY_REMOVED, Severity.HIGH, true,
                            oldOp.method(), oldOp.path(), location,
                            "响应字段 `" + oldProp.path()
                                    + "` 被删除；依赖该字段的下游会读到 undefined / null",
                            describeSchema(oldProp.node()), "removed",
                            oldOp.key().display() + " · " + location));
                    continue;
                }
                if (typeChanged(oldProp.node().type(), newProp.node().type())) {
                    changes.add(change(
                            ChangeType.RESPONSE_PROPERTY_TYPE_CHANGED, Severity.HIGH, true,
                            oldOp.method(), oldOp.path(), location,
                            "响应字段 `" + oldProp.path() + "` 类型由 `" + oldProp.node().type()
                                    + "` 改为 `" + newProp.node().type()
                                    + "`，强类型客户端反序列化会失败",
                            oldProp.node().type(), newProp.node().type(),
                            oldOp.key().display() + " · " + location));
                }
                addEnumRemoval(oldOp, location, "响应字段 `" + oldProp.path() + "`",
                        oldProp.node().enumValues(), newProp.node().enumValues(), changes);
            }

            for (Map.Entry<String, FlatProperty> propEntry : newProps.entrySet()) {
                if (oldProps.containsKey(propEntry.getKey())) {
                    continue;
                }
                FlatProperty newProp = propEntry.getValue();
                changes.add(change(
                        ChangeType.RESPONSE_PROPERTY_ADDED, Severity.INFO, false,
                        oldOp.method(), oldOp.path(), "responses." + status + "." + newProp.path(),
                        "响应新增字段 `" + newProp.path() + "`，对老客户端兼容",
                        "absent", describeSchema(newProp.node()),
                        oldOp.key().display() + " · responses." + status + "." + newProp.path()));
            }
        }
    }

    private void addEnumRemoval(OperationSpec op,
                                String location,
                                String subject,
                                Set<String> oldEnums,
                                Set<String> newEnums,
                                List<ApiChange> changes) {
        if (oldEnums == null || oldEnums.isEmpty() || newEnums == null || newEnums.isEmpty()) {
            return;
        }
        Set<String> removed = new LinkedHashSet<>(oldEnums);
        removed.removeAll(newEnums);
        if (removed.isEmpty()) {
            return;
        }
        changes.add(change(
                ChangeType.ENUM_VALUE_REMOVED, Severity.MEDIUM, true,
                op.method(), op.path(), location,
                subject + " 删除枚举值 " + String.join(", ", removed)
                        + "；仍在传该值的老客户端会被拒绝",
                String.join(",", oldEnums), String.join(",", newEnums),
                op.key().display() + " · " + location));
    }

    private DiffResult sortAndAssignIds(List<ApiChange> changes) {
        changes.sort(Comparator
                .comparingInt((ApiChange c) -> c.severity().rank()).reversed()
                .thenComparing(ApiChange::breaking, Comparator.reverseOrder())
                .thenComparing(ApiChange::path)
                .thenComparing(ApiChange::method)
                .thenComparing(c -> c.location() == null ? "" : c.location()));

        List<ApiChange> numbered = new ArrayList<>(changes.size());
        int index = 1;
        for (ApiChange change : changes) {
            numbered.add(change.withId(String.format("c-%03d", index++)));
        }
        return new DiffResult(List.copyOf(numbered));
    }

    private Map<String, ParamSpec> indexParameters(OperationSpec operation) {
        Map<String, ParamSpec> result = new LinkedHashMap<>();
        for (ParamSpec param : operation.parameters()) {
            result.put(param.key(), param);
        }
        return result;
    }

    private boolean typeChanged(String oldType, String newType) {
        return oldType != null && newType != null && !oldType.equals(newType);
    }

    private String describeParam(ParamSpec param) {
        return param.type() == null ? "parameter" : param.type();
    }

    private String describeSchema(SchemaNode node) {
        if (node == null || node.type() == null) {
            return "schema";
        }
        if (!node.enumValues().isEmpty()) {
            return node.type() + "[" + String.join("|", node.enumValues()) + "]";
        }
        return node.type();
    }

    private ApiChange change(ChangeType type,
                             Severity severity,
                             boolean breaking,
                             String method,
                             String path,
                             String location,
                             String detail,
                             String oldValue,
                             String newValue,
                             String evidence) {
        return new ApiChange(null, type, severity, breaking, method, path, location,
                detail, oldValue, newValue, evidence);
    }
}
