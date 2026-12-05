package com.contractguard.replay;

import com.contractguard.diff.FlatProperty;
import com.contractguard.diff.SchemaFlattener;
import com.contractguard.impact.EndpointMatcher;
import com.contractguard.spec.OperationSpec;
import com.contractguard.spec.ParamSpec;
import com.contractguard.spec.ParsedSpec;
import com.contractguard.spec.SchemaNode;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class TrafficReplayService {

    private final SchemaFlattener flattener;
    private final EndpointMatcher matcher;

    public TrafficReplayService(SchemaFlattener flattener, EndpointMatcher matcher) {
        this.flattener = flattener;
        this.matcher = matcher;
    }

    public ReplaySummary replay(TrafficSampleBundle bundle, ParsedSpec newSpec) {
        List<ReplayViolation> violations = new ArrayList<>();
        Set<String> failedSamples = new LinkedHashSet<>();
        int passed = 0;

        for (TrafficSample sample : bundle.samples()) {
            OperationSpec operation = findOperation(newSpec, sample);
            if (operation == null) {
                violations.add(new ReplayViolation(
                        sample.id(), sample.consumer(), sample.endpoint(),
                        "UNKNOWN_ENDPOINT", operationPath(sample),
                        "新契约中找不到该接口，调用会直接 404"));
                failedSamples.add(sample.id());
                continue;
            }

            int before = violations.size();
            validateParameters(sample, operation, violations);
            validateBody(sample, operation, violations);

            if (violations.size() > before) {
                failedSamples.add(sample.id());
            } else {
                passed++;
            }
        }

        return new ReplaySummary(
                bundle.source(),
                bundle.window(),
                bundle.samples().size(),
                passed,
                failedSamples.size(),
                List.copyOf(violations));
    }

    private OperationSpec findOperation(ParsedSpec spec, TrafficSample sample) {
        for (OperationSpec operation : spec.operations().values()) {
            if (operation.method().equalsIgnoreCase(sample.method())
                    && matcher.matches(operation.path(), sample.path())) {
                return operation;
            }
        }
        return null;
    }

    private void validateParameters(TrafficSample sample, OperationSpec operation, List<ReplayViolation> out) {
        for (ParamSpec param : operation.parameters()) {
            if ("path".equals(param.in())) {
                continue;
            }
            boolean present;
            if ("query".equals(param.in())) {
                present = sample.query().containsKey(param.name())
                        && sample.query().get(param.name()) != null;
            } else if ("header".equals(param.in())) {
                present = sample.hasHeader(param.name()) && sample.header(param.name()) != null;
            } else {
                continue;
            }
            if (!present) {
                if (param.required()) {
                    out.add(new ReplayViolation(
                            sample.id(), sample.consumer(), sample.endpoint(),
                            "MISSING_REQUIRED_PARAM", param.display(),
                            "新契约把 `" + param.name() + "` 设为必填 " + param.in()
                                    + " 参数，样本未携带"));
                }
                continue;
            }
            if ("query".equals(param.in())) {
                String issue = validateScalar(String.valueOf(sample.query().get(param.name())),
                        param.type(), param.enumValues());
                if (issue != null) {
                    out.add(new ReplayViolation(
                            sample.id(), sample.consumer(), sample.endpoint(),
                            "ENUM_NOT_ALLOWED", param.display(),
                            "query 参数 `" + param.name() + "` " + issue));
                }
            }
        }
    }

    private void validateBody(TrafficSample sample, OperationSpec operation, List<ReplayViolation> out) {
        SchemaNode requestBody = operation.requestBody();
        if (requestBody == null) {
            return;
        }
        JsonNode body = sample.body() == null || sample.body().isNull()
                ? null
                : sample.body();
        Map<String, FlatProperty> props = flattener.flatten(requestBody);

        for (FlatProperty prop : props.values()) {
            List<JsonNode> values = body == null ? List.of() : collect(body, prop.path());
            if (prop.required() && values.isEmpty()) {
                out.add(new ReplayViolation(
                        sample.id(), sample.consumer(), sample.endpoint(),
                        "MISSING_REQUIRED_FIELD", prop.path(),
                        "新契约把请求体字段 `" + prop.path() + "` 设为必填，样本未携带"));
                continue;
            }
            for (JsonNode value : values) {
                if (value == null || value.isNull()) {
                    continue;
                }
                String issue = validateValue(value, prop.node());
                if (issue != null) {
                    out.add(new ReplayViolation(
                            sample.id(), sample.consumer(), sample.endpoint(),
                            "TYPE_MISMATCH", prop.path(),
                            "请求体字段 `" + prop.path() + "` " + issue));
                }
            }
        }
    }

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

    private String validateValue(JsonNode value, SchemaNode schema) {
        String type = schema.type();
        if (type == null) {
            return null;
        }
        boolean matches = switch (type) {
            case "string" -> value.isTextual();
            case "integer" -> value.isIntegralNumber();
            case "number" -> value.isNumber();
            case "boolean" -> value.isBoolean();
            case "array" -> value.isArray();
            case "object" -> value.isObject();
            default -> true;
        };
        if (!matches) {
            return "期望 `" + type + "`，样本实际是 `" + value.getNodeType() + "`";
        }
        if ("string".equals(type) && !schema.enumValues().isEmpty()
                && !schema.enumValues().contains(value.asText())) {
            return "值 `" + value.asText() + "` 不在允许的枚举 " + schema.enumValues() + " 中";
        }
        return null;
    }

    private String validateScalar(String raw, String type, Set<String> enumValues) {
        if (type != null) {
            boolean matches = switch (type) {
                case "integer" -> raw.matches("-?\\d+");
                case "number" -> raw.matches("-?\\d+(\\.\\d+)?");
                case "boolean" -> "true".equalsIgnoreCase(raw) || "false".equalsIgnoreCase(raw);
                default -> true;
            };
            if (!matches) {
                return "期望 `" + type + "`，实际是 `" + raw + "`";
            }
        }
        if (enumValues != null && !enumValues.isEmpty() && !enumValues.contains(raw)) {
            return "值 `" + raw + "` 不在允许的枚举 " + enumValues + " 中";
        }
        return null;
    }

    private String operationPath(TrafficSample sample) {
        return sample.method().toUpperCase() + " " + sample.path();
    }
}
