package com.sabrinadecker.scheduling.web;

import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/health")
public class HealthController {

    /** Probe build + what Origin the API actually sees (via proxy vs direct). */
    @GetMapping
    public Map<String, String> health(HttpServletRequest request) {
        Map<String, String> body = new LinkedHashMap<>();
        body.put("status", "ok");
        body.put("app", "thayse-soek");
        body.put("cors", "disabled");
        body.put("build", "cors-nuclear-2");
        body.put("seenOrigin", nullToEmpty(request.getHeader("Origin")));
        body.put("seenHost", nullToEmpty(request.getHeader("Host")));
        body.put("seenXForwardedProto", nullToEmpty(request.getHeader("X-Forwarded-Proto")));
        body.put("seenXForwardedHost", nullToEmpty(request.getHeader("X-Forwarded-Host")));
        return body;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
