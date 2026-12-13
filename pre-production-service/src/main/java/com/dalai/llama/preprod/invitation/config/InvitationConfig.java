package com.dalai.llama.preprod.invitation.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Beans private to the invitation studio. Deliberately no @EnableAsync and no shared executor:
 * portrait jobs get their own small pool so they can never starve the rest of the service. */
@Configuration
@EnableConfigurationProperties(InvitationProperties.class)
public class InvitationConfig {

    @Bean(name = "invitationJobExecutor", destroyMethod = "shutdown")
    public ExecutorService invitationJobExecutor() {
        return Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "invitation-job");
            t.setDaemon(true);
            return t;
        });
    }

    @Bean(name = "invitationClock")
    public Clock invitationClock() {
        return Clock.systemUTC();
    }
}
