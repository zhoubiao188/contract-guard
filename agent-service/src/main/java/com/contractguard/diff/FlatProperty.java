package com.contractguard.diff;

import com.contractguard.spec.SchemaNode;

/**
 * 把嵌套 schema 摊平成 "items[].sku" 这样的字段路径。
 * required 表示整条父链上每一级都被声明为必填。
 */
public record FlatProperty(String path, SchemaNode node, boolean required) {
}
