package com.cbsm.skuassigner;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@CrossOrigin(origins = "*")
public class AuthController {

    private final JwtService jwtService;
    private final String configuredUsername;
    private final String configuredPassword;

    public AuthController(
            JwtService jwtService,
            @Value("${app.auth.username}") String configuredUsername,
            @Value("${app.auth.password}") String configuredPassword) {
        this.jwtService = jwtService;
        this.configuredUsername = configuredUsername;
        this.configuredPassword = configuredPassword;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("status", "UP", "app", "Automatic SKU Assigner");
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@RequestBody Map<String, String> body) {
        String user = body.getOrDefault("username", "").trim();
        String pass = body.getOrDefault("password", "");
        if (!configuredUsername.equals(user) || !configuredPassword.equals(pass)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("success", false, "message", "Invalid username or password."));
        }
        String token = jwtService.generateToken(user);
        return ResponseEntity.ok(Map.of(
                "success", true,
                "data", Map.of("token", token, "username", user)
        ));
    }

    @GetMapping("/me")
    public ResponseEntity<Map<String, Object>> me(@RequestHeader(value = "Authorization", required = false) String auth) {
        if (auth == null || !auth.startsWith("Bearer ")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("success", false));
        }
        try {
            String user = jwtService.validateAndGetUsername(auth.substring(7));
            return ResponseEntity.ok(Map.of("success", true, "data", Map.of("username", user)));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("success", false));
        }
    }
}
