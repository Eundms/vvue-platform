package io.vvue.smoke;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(OutputCaptureExtension.class)
class LoggingSmokeTest {
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration(excludeName = {
        "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration",
        "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
        "org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration",
        "org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration",
        "org.springframework.boot.actuate.autoconfigure.security.servlet.ManagementWebSecurityAutoConfiguration"
    })
    @RestController
    static class App {
        @GetMapping("/items/{id}")
        String requestId() {
            MDC.put("unrelated", "private-mdc");
            return MDC.get("requestId");
        }
    }

    @Test void autoConfigurationAndRealHttp(CapturedOutput output) throws Exception {
        String requestId;
        try (var app = new SpringApplicationBuilder(App.class).run(
                "--spring.config.name=isolated-logging-test", "--server.port=0",
                "--server.address=127.0.0.1", "--spring.application.name=probe",
                "--logging.structured.format.console=logstash")) {
            var port = app.getEnvironment().getRequiredProperty("local.server.port");
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port
                    + "/items/private-item?token=private-query"))
                    .header("X-Request-Id", "external").header("Cookie", "session=private-cookie").build();
            var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            requestId = response.headers().firstValue("X-Request-Id").orElseThrow();
            assertNotEquals("external", requestId);
            assertEquals(requestId, response.body());
        }
        var events = output.getOut().lines().filter(l -> l.contains("io.vvue.platform.http")).toList();
        assertEquals(1, events.size());
        var line = events.get(0);
        assertTrue(line.startsWith("{") && line.contains("/items/{id}") && line.contains("probe"));
        assertTrue(line.contains(requestId) && line.contains("durationMs"));
        assertFalse(line.contains("private-"));
    }
}
