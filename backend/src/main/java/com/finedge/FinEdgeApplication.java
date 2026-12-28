package com.finedge;

import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class FinEdgeApplication {

    public static void main(String[] args) {
        // The PostgreSQL driver sends Java's time zone name to the database. Windows in India reports the
        // old name "Asia/Calcutta", which our PostgreSQL image rejects. UTC works on every machine.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(FinEdgeApplication.class, args);
    }
}
