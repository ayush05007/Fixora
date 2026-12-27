package com.fixora.backend;

import com.fixora.backend.config.PairingTokenCliRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class FixoraBackendApplication {

    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(FixoraBackendApplication.class);
        application.setWebApplicationType(resolveWebApplicationType(args));
        application.run(args);
    }

    public static WebApplicationType resolveWebApplicationType(String[] args) {
        if (args != null) {
            String resetFlag = "--" + PairingTokenCliRunner.RESET_OPTION;
            for (String arg : args) {
                if (resetFlag.equals(arg) || (arg != null && arg.startsWith(resetFlag + "="))) {
                    return WebApplicationType.NONE;
                }
            }
        }
        return WebApplicationType.SERVLET;
    }
}
