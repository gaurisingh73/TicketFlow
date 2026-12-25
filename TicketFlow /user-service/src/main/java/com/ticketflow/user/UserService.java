package com.ticketflow.user;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserService {
    private final JdbcTemplate jdbc;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(10);
    private final SecureRandom random = new SecureRandom();
    public UserService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record User(UUID id, String name, String email) {}
    public record Session(UUID userId, String name, String email, String token) {}
    private record Account(User user, String hash) {}

    @Transactional
    public Session register(String name, String email, String password) {
        if (name == null || name.isBlank() || name.length() > 100) bad("Name must be 1–100 characters");
        email = normalizeEmail(email);
        if (password == null || password.length() < 8 || password.getBytes(StandardCharsets.UTF_8).length > 72)
            bad("Password must be at least 8 characters and at most 72 UTF-8 bytes");
        var user = new User(UUID.randomUUID(), name.trim(), email);
        int inserted = jdbc.update("INSERT INTO users(id,name,email,password_hash) VALUES (?,?,?,?) ON CONFLICT(email) DO NOTHING",
                user.id(), user.name(), user.email(), passwords.encode(password));
        if (inserted == 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered; sign in");
        return issue(user);
    }

    @Transactional
    public Session login(String email, String password) {
        email = normalizeEmail(email);
        var users = jdbc.query("SELECT id,name,email,password_hash FROM users WHERE email=?",
                (r,n) -> new Account(new User(r.getObject(1,UUID.class), r.getString(2), r.getString(3)), r.getString(4)), email);
        if (password == null || password.getBytes(StandardCharsets.UTF_8).length > 72
                || users.isEmpty() || !passwords.matches(password, users.getFirst().hash()))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        return issue(users.getFirst().user());
    }

    public Optional<User> validate(String token) {
        if (token == null || token.length() != 43) return Optional.empty();
        return jdbc.query("""
           SELECT u.id,u.name,u.email FROM users u JOIN sessions s ON s.user_id=u.id
           WHERE s.token_hash=? AND s.expires_at>now()
           """, (r,n)->new User(r.getObject(1,UUID.class),r.getString(2),r.getString(3)), digest(token))
           .stream().findFirst();
    }

    public void logout(String token) { jdbc.update("DELETE FROM sessions WHERE token_hash=?", digest(token)); }

    private Session issue(User user) {
        byte[] bytes = new byte[32]; random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbc.update("INSERT INTO sessions(token_hash,user_id,expires_at) VALUES (?,?,now()+interval '24 hours')", digest(token), user.id());
        return new Session(user.id(), user.name(), user.email(), token);
    }
    private static String normalizeEmail(String email) {
        if (email == null || email.length() > 254 || !email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) bad("Enter a valid email");
        return email.trim().toLowerCase(Locale.ROOT);
    }
    private static String digest(String input) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
    private static void bad(String message) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
}
