package com.contractguard.diff;

public enum ChangeType {

    OPERATION_REMOVED("删除接口", true, Severity.CRITICAL),
    OPERATION_ADDED("新增接口", false, Severity.INFO),

    PARAMETER_REQUIRED_ADDED("新增必填参数", true, Severity.HIGH),
    PARAMETER_OPTIONAL_ADDED("新增可选参数", false, Severity.INFO),
    PARAMETER_REMOVED("删除参数", false, Severity.LOW),
    PARAMETER_TYPE_CHANGED("参数类型变化", true, Severity.HIGH),
    PARAMETER_REQUIRED_UPGRADED("参数改为必填", true, Severity.HIGH),

    REQUEST_BODY_REMOVED("删除请求体定义", true, Severity.HIGH),
    REQUEST_PROPERTY_REQUIRED_ADDED("请求体新增必填字段", true, Severity.HIGH),
    REQUEST_PROPERTY_OPTIONAL_ADDED("请求体新增可选字段", false, Severity.INFO),
    REQUEST_PROPERTY_REMOVED("请求体删除字段", false, Severity.LOW),
    REQUEST_PROPERTY_REQUIRED_UPGRADED("请求体字段改为必填", true, Severity.HIGH),
    REQUEST_PROPERTY_TYPE_CHANGED("请求体字段类型变化", true, Severity.HIGH),

    RESPONSE_PROPERTY_REMOVED("响应字段删除", true, Severity.HIGH),
    RESPONSE_PROPERTY_ADDED("响应字段新增", false, Severity.INFO),
    RESPONSE_PROPERTY_TYPE_CHANGED("响应字段类型变化", true, Severity.HIGH),
    RESPONSE_STATUS_REMOVED("响应状态码删除", true, Severity.HIGH),

    ENUM_VALUE_REMOVED("删除枚举值", true, Severity.MEDIUM),
    SECURITY_REQUIREMENT_ADDED("新增鉴权要求", true, Severity.HIGH);

    private final String label;
    private final boolean breaking;
    private final Severity defaultSeverity;

    ChangeType(String label, boolean breaking, Severity defaultSeverity) {
        this.label = label;
        this.breaking = breaking;
        this.defaultSeverity = defaultSeverity;
    }

    public String label() {
        return label;
    }

    public boolean defaultBreaking() {
        return breaking;
    }

    public Severity defaultSeverity() {
        return defaultSeverity;
    }
}
