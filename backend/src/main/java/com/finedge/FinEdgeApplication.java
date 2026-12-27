package com.finedge;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class FinEdgeApplication {

    public static void main(String[] args) {
        SpringApplication.run(FinEdgeApplication.class, args);
    }
}
