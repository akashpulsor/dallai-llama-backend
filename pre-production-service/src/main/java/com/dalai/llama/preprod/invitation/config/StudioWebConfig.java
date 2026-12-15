package com.dalai.llama.preprod.invitation.config;

import com.dalai.llama.preprod.invitation.web.StudioCallerResolver;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

/** Lets studio endpoints take the calling account as a {@code @StudioCaller UUID} parameter. */
@Configuration
public class StudioWebConfig implements WebMvcConfigurer {

    private final StudioCallerResolver studioCaller;

    public StudioWebConfig(StudioCallerResolver studioCaller) {
        this.studioCaller = studioCaller;
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(studioCaller);
    }
}
