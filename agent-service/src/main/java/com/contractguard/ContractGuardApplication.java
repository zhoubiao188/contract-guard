package com.contractguard;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ContractGuardApplication {

    public static void main(String[] args) {
        SpringApplication.run(ContractGuardApplication.class, args);
    }
}
