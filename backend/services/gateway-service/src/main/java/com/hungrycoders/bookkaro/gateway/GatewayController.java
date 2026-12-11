package com.hungrycoders.bookkaro.gateway;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The gateway's own two answers (everything else is forwarded to a service):
 *   GET /gateway/health  -> "ok" (the uptime check and quick manual checks use it)
 *   /gateway/not-found   -> 404 in our error format, for /api/... paths no service owns and for /internal/...
 *                           (service-to-service endpoints are never reachable from outside). The route
 *                           "no-such-api" in application.yml forwards those requests here.
 */
@RestController
class GatewayController {

    @GetMapping("/gateway/health")
    String health() {
        return "ok";
    }

    @RequestMapping("/gateway/not-found")
    ResponseEntity<String> notFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body("""
                        {"title":"Not Found","status":404,"detail":"No service handles this path","code":"NOT_FOUND"}""");
    }
}
