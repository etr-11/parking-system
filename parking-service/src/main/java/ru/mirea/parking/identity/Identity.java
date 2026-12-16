package ru.mirea.parking.identity;

import jakarta.persistence.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import javax.crypto.spec.SecretKeySpec;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Entity
@Table(name="accounts")
class Account {
    @Id UUID id;
    String email;
    String passwordHash;
    String role;
    protected Account() {}
    Account(String email, String passwordHash, String role) {
        this.id = UUID.randomUUID();
        this.email = email;
        this.passwordHash = passwordHash;
        this.role = role;
    }
}

interface Accounts extends JpaRepository<Account, UUID> {
    Optional<Account> findByEmail(String email);
}

record Credentials(@NotBlank @Email @Size(max=254) String email, @NotBlank @Size(min=8, max=72) String password) {}
record Registration(UUID id) {}
record AccessToken(String accessToken, String tokenType) {}

@Service
class IdentityService {
    private final Accounts accounts;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();
    private final JwtEncoder tokens;

    IdentityService(Accounts accounts, @Value("${app.jwt-secret}") String secret) {
        this.accounts = accounts;
        this.tokens = new NimbusJwtEncoder(new ImmutableSecret<>(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
    }

    Registration register(Credentials input) {
        try {
            return new Registration(accounts.saveAndFlush(new Account(normalize(input.email()), hash(input.password()), "USER")).id);
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
        }
    }

    AccessToken login(Credentials input) {
        var account = accounts.findByEmail(normalize(input.email()))
                .filter(row -> input.password().getBytes(StandardCharsets.UTF_8).length <= 72 && passwords.matches(input.password(), row.passwordHash))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials"));
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder().subject(account.id.toString()).issuedAt(now)
                .expiresAt(now.plusSeconds(3600)).claim("roles", List.of(account.role)).build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return new AccessToken(tokens.encode(JwtEncoderParameters.from(header, claims)).getTokenValue(), "Bearer");
    }

    private String hash(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password exceeds 72 UTF-8 bytes");
        }
        return passwords.encode(password);
    }

    private String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    @Bean
    ApplicationRunner admin(@Value("${app.admin-email}") String email, @Value("${app.admin-password}") String password) {
        return args -> {
            String normalized = normalize(email);
            if (accounts.findByEmail(normalized).isEmpty()) {
                try {
                    accounts.saveAndFlush(new Account(normalized, hash(password), "ADMIN"));
                } catch (DataIntegrityViolationException ex) {
                    if (accounts.findByEmail(normalized).filter(account -> "ADMIN".equals(account.role)).isEmpty()) throw ex;
                }
            }
        };
    }
}

@RestController
@RequestMapping("/api/auth")
class IdentityController {
    private final IdentityService identity;
    IdentityController(IdentityService identity) { this.identity = identity; }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    Registration register(@Valid @RequestBody Credentials input) { return identity.register(input); }

    @PostMapping("/login")
    AccessToken login(@Valid @RequestBody Credentials input) { return identity.login(input); }
}
