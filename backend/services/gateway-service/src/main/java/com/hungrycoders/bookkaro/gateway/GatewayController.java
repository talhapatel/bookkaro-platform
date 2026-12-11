package com.hungrycoders.bookkaro.gateway;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints served by the gateway itself: a health check, and the 404 response used by the no-such-api route
 * for unknown /api paths and for /internal/**.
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
