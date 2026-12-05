package com.contractguard.spec;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 一个刻意收窄的 OpenAPI 3 解析器：
 * 只保留契约 diff 需要的 paths / parameters / requestBody / responses / security，
 * 支持本地 $ref、allOf 合并与常用 JSON Schema 字段，不依赖 swagger-parser。
 */
@Component
public class OpenApiSpecParser {

    private static final List<String> HTTP_METHODS =
            List.of("get", "post", "put", "patch", "delete", "head", "options");
    private static final int MAX_DEPTH = 12;

    private final ObjectMapper jsonMapper = new ObjectMapper();
    private final ObjectMapper yamlMapper = new ObjectMapper(new YAMLFactory());

    public ParsedSpec parse(String content) {
        if (content == null || content.isBlank()) {
            throw new SpecParseException("规格内容为空");
        }
        JsonNode root = readTree(content.stripLeading());
        JsonNode paths = root.path("paths");
        if (!paths.isObject() || paths.size() == 0) {
            throw new SpecParseException("OpenAPI 文档缺少 paths 节点");
        }

        Map<OperationKey, OperationSpec> operations = new LinkedHashMap<>();
        Iterator<Map.Entry<String, JsonNode>> pathIt = paths.fields();
        while (pathIt.hasNext()) {
            Map.Entry<String, JsonNode> pathEntry = pathIt.next();
            String path = pathEntry.getKey();
            JsonNode pathItem = pathEntry.getValue();
            List<ParamSpec> sharedParams = readParameters(pathItem.path("parameters"), root);

            for (String method : HTTP_METHODS) {
                JsonNode opNode = pathItem.path(method);
                if (!opNode.isObject()) {
                    continue;
                }
                OperationSpec operation = readOperation(method, path, opNode, sharedParams, root);
                operations.put(operation.key(), operation);
            }
        }

        if (operations.isEmpty()) {
            throw new SpecParseException("OpenAPI 文档中没有可识别的 HTTP 操作");
        }
        String title = text(root.path("info"), "title", "未命名服务");
        String version = text(root.path("info"), "version", "unknown");
        return new ParsedSpec(title, version, operations);
    }

    private JsonNode readTree(String content) {
        try {
            if (content.startsWith("{") || content.startsWith("[")) {
                return jsonMapper.readTree(content);
            }
            return yamlMapper.readTree(content);
        } catch (Exception e) {
            throw new SpecParseException("无法解析 OpenAPI 文档: " + e.getMessage(), e);
        }
    }

    private OperationSpec readOperation(String method,
                                        String path,
                                        JsonNode opNode,
                                        List<ParamSpec> sharedParams,
                                        JsonNode root) {
        Map<String, ParamSpec> params = new LinkedHashMap<>();
        for (ParamSpec p : sharedParams) {
            params.put(p.key(), p);
        }
        for (ParamSpec p : readParameters(opNode.path("parameters"), root)) {
            params.put(p.key(), p);
        }

        SchemaNode requestBody = null;
        JsonNode requestBodyNode = opNode.path("requestBody");
        if (requestBodyNode.isObject()) {
            JsonNode resolved = resolveNode(requestBodyNode, root, new HashSet<>());
            JsonNode schemaNode = pickContentSchema(resolved.path("content"));
            if (schemaNode != null) {
                requestBody = toSchema(schemaNode, root, new HashSet<>(), 0);
            }
        }

        Map<String, SchemaNode> responses = new LinkedHashMap<>();
        JsonNode responsesNode = opNode.path("responses");
        if (responsesNode.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> it = responsesNode.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> entry = it.next();
                JsonNode resolved = resolveNode(entry.getValue(), root, new HashSet<>());
                JsonNode schemaNode = pickContentSchema(resolved.path("content"));
                responses.put(entry.getKey(),
                        schemaNode == null ? SchemaNode.EMPTY : toSchema(schemaNode, root, new HashSet<>(), 0));
            }
        }

        JsonNode opSecurity = opNode.path("security");
        boolean secured;
        if (opSecurity.isArray()) {
            secured = opSecurity.size() > 0;
        } else {
            JsonNode rootSecurity = root.path("security");
            secured = rootSecurity.isArray() && rootSecurity.size() > 0;
        }

        return new OperationSpec(
                method,
                path,
                text(opNode, "summary", ""),
                new ArrayList<>(params.values()),
                requestBody,
                responses,
                secured);
    }

    private List<ParamSpec> readParameters(JsonNode arrayNode, JsonNode root) {
        List<ParamSpec> result = new ArrayList<>();
        if (!arrayNode.isArray()) {
            return result;
        }
        for (JsonNode raw : arrayNode) {
            JsonNode node = resolveNode(raw, root, new HashSet<>());
            String name = text(node, "name", "");
            String in = text(node, "in", "");
            if (name.isEmpty() || in.isEmpty()) {
                continue;
            }
            boolean required = node.path("required").asBoolean(false) || "path".equals(in);
            JsonNode schema = resolveNode(node.path("schema"), root, new HashSet<>());
            String type = schemaType(schema);
            Set<String> enums = readEnums(schema);
            result.add(new ParamSpec(name, in, required, type, enums));
        }
        return result;
    }

    private SchemaNode toSchema(JsonNode raw, JsonNode root, Set<String> refStack, int depth) {
        if (raw == null || raw.isMissingNode() || raw.isNull() || depth > MAX_DEPTH) {
            return SchemaNode.EMPTY;
        }
        JsonNode node = mergeAllOf(raw, root, refStack, depth);

        String type = schemaType(node);
        String format = node.path("format").isTextual() ? node.path("format").asText() : null;

        Set<String> required = new LinkedHashSet<>();
        node.path("required").forEach(item -> required.add(item.asText()));

        Map<String, SchemaNode> properties = new LinkedHashMap<>();
        JsonNode propsNode = node.path("properties");
        if (propsNode.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> it = propsNode.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> entry = it.next();
                properties.put(entry.getKey(),
                        toSchema(entry.getValue(), root, new HashSet<>(refStack), depth + 1));
            }
        }

        SchemaNode items = null;
        JsonNode itemsNode = node.path("items");
        if (itemsNode.isObject() || itemsNode.isArray() || itemsNode.isTextual()) {
            items = toSchema(itemsNode, root, new HashSet<>(refStack), depth + 1);
        }

        Set<String> enums = readEnums(node);
        boolean nullable = node.path("nullable").asBoolean(false) || type == null;

        if (type == null) {
            if (!properties.isEmpty()) {
                type = "object";
            } else if (items != null) {
                type = "array";
            } else if (!enums.isEmpty()) {
                type = "string";
            }
        }
        return new SchemaNode(type, format, required, properties, items, enums, nullable);
    }

    private JsonNode mergeAllOf(JsonNode raw, JsonNode root, Set<String> refStack, int depth) {
        if (raw == null || raw.isMissingNode() || depth > MAX_DEPTH) {
            return jsonMapper.createObjectNode();
        }
        JsonNode node = resolveNode(raw, root, refStack);
        JsonNode allOf = node.path("allOf");
        if (!allOf.isArray() || allOf.size() == 0) {
            return node;
        }

        ObjectNode merged = jsonMapper.createObjectNode();
        node.fields().forEachRemaining(entry -> {
            if (!"allOf".equals(entry.getKey())) {
                merged.set(entry.getKey(), entry.getValue());
            }
        });
        ObjectNode properties = merged.has("properties") && merged.get("properties").isObject()
                ? (ObjectNode) merged.get("properties")
                : merged.putObject("properties");
        ArrayNode required = merged.has("required") && merged.get("required").isArray()
                ? (ArrayNode) merged.get("required")
                : merged.putArray("required");

        for (JsonNode part : allOf) {
            JsonNode resolvedPart = mergeAllOf(part, root, new HashSet<>(refStack), depth + 1);
            JsonNode partProps = resolvedPart.path("properties");
            if (partProps.isObject()) {
                Iterator<Map.Entry<String, JsonNode>> it = partProps.fields();
                while (it.hasNext()) {
                    Map.Entry<String, JsonNode> entry = it.next();
                    properties.set(entry.getKey(), entry.getValue());
                }
            }
            for (JsonNode req : resolvedPart.path("required")) {
                if (!containsText(required, req.asText())) {
                    required.add(req.asText());
                }
            }
            if (!merged.has("type") && resolvedPart.has("type")) {
                merged.set("type", resolvedPart.get("type"));
            }
        }
        return merged;
    }

    private JsonNode resolveNode(JsonNode node, JsonNode root, Set<String> seenRefs) {
        JsonNode current = node;
        int guard = 0;
        while (current != null && current.isObject() && current.has("$ref") && guard++ < MAX_DEPTH) {
            String ref = current.path("$ref").asText();
            if (!ref.startsWith("#/") || !seenRefs.add(ref)) {
                return jsonMapper.createObjectNode();
            }
            JsonNode target = root.at(ref.substring(1));
            if (target.isMissingNode()) {
                return current;
            }
            current = target;
        }
        return current == null ? jsonMapper.createObjectNode() : current;
    }

    private JsonNode pickContentSchema(JsonNode content) {
        if (!content.isObject() || content.size() == 0) {
            return null;
        }
        JsonNode chosen = content.get("application/json");
        if (chosen == null) {
            Iterator<JsonNode> it = content.elements();
            if (it.hasNext()) {
                chosen = it.next();
            }
        }
        if (chosen == null) {
            return null;
        }
        JsonNode schema = chosen.path("schema");
        return schema.isMissingNode() || schema.isNull() ? null : schema;
    }

    private String schemaType(JsonNode node) {
        JsonNode typeNode = node.path("type");
        if (typeNode.isTextual()) {
            return typeNode.asText();
        }
        if (typeNode.isArray()) {
            for (JsonNode item : typeNode) {
                if (item.isTextual() && !"null".equals(item.asText())) {
                    return item.asText();
                }
            }
        }
        return null;
    }

    private Set<String> readEnums(JsonNode node) {
        Set<String> enums = new LinkedHashSet<>();
        JsonNode enumNode = node.path("enum");
        if (enumNode.isArray()) {
            enumNode.forEach(item -> enums.add(item.asText()));
        }
        return enums;
    }

    private boolean containsText(ArrayNode array, String text) {
        for (JsonNode item : array) {
            if (item.asText().equals(text)) {
                return true;
            }
        }
        return false;
    }

    private String text(JsonNode node, String field, String fallback) {
        JsonNode value = node.path(field);
        return value.isTextual() && !value.asText().isBlank() ? value.asText() : fallback;
    }
}
