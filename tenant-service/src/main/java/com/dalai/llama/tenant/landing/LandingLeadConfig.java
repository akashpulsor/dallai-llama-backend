package com.dalai.llama.tenant.landing;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Registers {@link LandingLeadProperties}; one config class per module, as elsewhere. */
@Configuration
@EnableConfigurationProperties(LandingLeadProperties.class)
public class LandingLeadConfig {
}
