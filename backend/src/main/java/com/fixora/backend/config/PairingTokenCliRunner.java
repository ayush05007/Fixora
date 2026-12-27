package com.fixora.backend.config;

import com.fixora.backend.service.PairingTokenService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

import java.io.PrintStream;

/**
 * Local CLI mechanism to explicitly reset and revoke the Agent pairing token.
 * Triggered only when started with {@code --reset-pairing-token}.
 */
@Component
public class PairingTokenCliRunner implements ApplicationRunner {

    public static final String RESET_OPTION = "reset-pairing-token";

    private final PairingTokenService pairingTokenService;
    private final PrintStream output;
    private final Runnable exitHandler;

    @Autowired
    public PairingTokenCliRunner(
            PairingTokenService pairingTokenService,
            ConfigurableApplicationContext applicationContext
    ) {
        this(
                pairingTokenService,
                System.out,
                () -> System.exit(SpringApplication.exit(applicationContext, () -> 0))
        );
    }

    PairingTokenCliRunner(
            PairingTokenService pairingTokenService,
            PrintStream output,
            Runnable exitHandler
    ) {
        this.pairingTokenService = pairingTokenService;
        this.output = output;
        this.exitHandler = exitHandler;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!args.containsOption(RESET_OPTION)) {
            return;
        }
        pairingTokenService.resetToken();
        output.println("Fixora pairing token has been reset. Any active Agent session was disconnected.");
        exitHandler.run();
    }
}
