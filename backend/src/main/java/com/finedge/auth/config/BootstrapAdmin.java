package com.finedge.auth.config;

import com.finedge.auth.service.UserAdminService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Creates the first administrator on startup, because only an admin can create staff. */
@Component
class BootstrapAdmin implements ApplicationRunner {

    @ConfigurationProperties("finedge.bootstrap-admin")
    record Properties(String email, String password) {

        @Override
        public String toString() {
            return "BootstrapAdmin.Properties[password=***]";
        }
    }

    private final Properties properties;
    private final UserAdminService userAdminService;

    BootstrapAdmin(Properties properties, UserAdminService userAdminService) {
        this.properties = properties;
        this.userAdminService = userAdminService;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.email().isBlank() && !properties.password().isBlank()) {
            userAdminService.createFirstAdmin(properties.email(), properties.password());
        }
    }
}
