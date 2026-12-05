package com.contractguard.spec;

import java.util.Set;

public record ParamSpec(
        String name,
        String in,
        boolean required,
        String type,
        Set<String> enumValues
) {

    public String key() {
        return name + "|" + in;
    }

    public String display() {
        return in + ":" + name;
    }
}
