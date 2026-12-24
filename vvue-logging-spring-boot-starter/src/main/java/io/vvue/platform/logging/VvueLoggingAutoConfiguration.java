package io.vvue.platform.logging;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

@AutoConfiguration
@ConditionalOnClass(name = {"org.springframework.web.filter.OncePerRequestFilter",
        "jakarta.servlet.Filter", "org.slf4j.LoggerFactory"})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "vvue.logging", name = "enabled", matchIfMissing = true)
public class VvueLoggingAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    VvueRequestLoggingFilter vvueRequestLoggingFilter(Environment env) {
        return new VvueRequestLoggingFilter(
                env.getProperty("spring.application.name", "application"),
                env.getProperty("vvue.logging.trust-request-id", Boolean.class, false),
                env.getProperty("logging.structured.format.console", "").isBlank());
    }
}
