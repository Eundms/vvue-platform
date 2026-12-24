package io.vvue.platform.logging;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.json.JsonWriter;
import org.springframework.core.Ordered;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

/** Reports a servlet request once, at completion for asynchronous responses. */
public final class VvueRequestLoggingFilter extends OncePerRequestFilter implements Ordered {
    private static final Logger LOG = LoggerFactory.getLogger("io.vvue.platform.http");
    private static final String HEADER = "X-Request-Id";
    private static final String ID = VvueRequestLoggingFilter.class.getName() + ".id";
    private static final Pattern SAFE_ID = Pattern.compile("[a-zA-Z0-9_-]{1,64}");
    private static final JsonWriter<Map<String,Object>> JSON = JsonWriter.standard();
    private final String service;
    private final boolean trustId;
    private final boolean jsonMessage;

    public VvueRequestLoggingFilter(String service, boolean trustId, boolean jsonMessage) {
        this.service = service;
        this.trustId = trustId;
        this.jsonMessage = jsonMessage;
    }

    @Override public int getOrder() { return Ordered.HIGHEST_PRECEDENCE + 20; }
    @Override protected boolean shouldNotFilterAsyncDispatch() { return false; }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws IOException, ServletException {
        String id = (String) request.getAttribute(ID);
        boolean first = id == null;
        if (first) {
            String incoming = trustId ? request.getHeader(HEADER) : null;
            id = incoming != null && SAFE_ID.matcher(incoming).matches()
                    ? incoming : UUID.randomUUID().toString();
            request.setAttribute(ID, id);
            response.setHeader(HEADER, id);
        }
        long start = System.nanoTime();
        var previous = MDC.getCopyOfContextMap();
        MDC.put("requestId", id);
        boolean failed = true;
        try {
            chain.doFilter(request, response);
            failed = false;
        } finally {
            try {
                if (first) finish(request, response, id, start, failed);
            } finally {
                if (previous == null) MDC.clear();
                else MDC.setContextMap(previous);
            }
        }
    }

    private void finish(HttpServletRequest request, HttpServletResponse response,
                        String id, long start, boolean failed) {
        // Never fall back to raw URI, query, headers, body or exception text.
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String route = pattern == null ? "unmatched" : pattern.toString();
        String method = request.getMethod();
        if (!failed && request.isAsyncStarted()) {
            try {
                request.getAsyncContext().addListener(new AsyncListener() {
                    @Override public void onComplete(AsyncEvent event) {
                        write(id, method, route, response.getStatus(), start);
                    }
                    @Override public void onError(AsyncEvent event) {}
                    @Override public void onTimeout(AsyncEvent event) {}
                    @Override public void onStartAsync(AsyncEvent event) {
                        event.getAsyncContext().addListener(this);
                    }
                });
                return;
            } catch (IllegalStateException completed) {
                // The async context completed between isAsyncStarted and addListener.
            }
        }
        int status = response.getStatus();
        write(id, method, route, failed && status < 400 ? 500 : status, start);
    }

    private void write(String id, String method, String route, int status, long start) {
        if (!LOG.isInfoEnabled()) return;
        var fields = new LinkedHashMap<String,Object>();
        fields.put("event", "http.request");
        fields.put("service", service);
        fields.put("requestId", id);
        fields.put("method", method);
        fields.put("route", route);
        fields.put("status", status);
        fields.put("durationMs", (System.nanoTime() - start) / 1_000_000);
        // A structured console encoder also serializes MDC. Isolate this event
        // from arbitrary controller values and from async completion threads.
        var previous = MDC.getCopyOfContextMap();
        try {
            MDC.clear();
            MDC.put("requestId", id);
            if (jsonMessage) {
                LOG.info("{}", JSON.writeToString(fields));
            } else {
                fields.remove("requestId");
                var event = LOG.atInfo();
                fields.forEach(event::addKeyValue);
                event.log("http.request");
            }
        } finally {
            if (previous == null) MDC.clear();
            else MDC.setContextMap(previous);
        }
    }
}
