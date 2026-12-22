package com.sriram;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
class AuthController {
    record Login(String email, String password) {}
    record Forgot(String email, String from) {}
    record Reset(String token, String password) {}

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);
    private final JdbcTemplate db;
    private final BCryptPasswordEncoder encoder;
    private final Auth auth;
    private final ObjectProvider<JavaMailSender> mail;
    private final String baseUrl, mailHost, mailFrom;
    /** key -> {count, window start}. Limits password guessing and reset mail spam. */
    private final Map<String, long[]> attempts = new ConcurrentHashMap<>();

    AuthController(JdbcTemplate db, BCryptPasswordEncoder encoder, Auth auth, ObjectProvider<JavaMailSender> mail,
                   @Value("${app.base-url}") String baseUrl, @Value("${spring.mail.host:}") String mailHost,
                   @Value("${app.mail-from}") String mailFrom) {
        this.db = db;
        this.encoder = encoder;
        this.auth = auth;
        this.mail = mail;
        this.baseUrl = baseUrl;
        this.mailHost = mailHost;
        this.mailFrom = mailFrom;
    }

    @GetMapping("/me")
    Map<String, Object> me(HttpServletRequest request) {
        Auth.User user = auth.current(request);
        return user == null ? Map.of() : Map.of("id", user.id(), "email", user.email(), "admin", user.admin());
    }

    @PostMapping("/signup")
    Map<String, Object> signup(@RequestBody Login body, HttpServletRequest request) {
        String email = clean(body.email());
        checkPassword(body.password());
        if (!email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+") || email.length() > 200) throw bad("Enter a valid email");
        if (db.queryForObject("select count(*) from users where email = ?", Integer.class, email) > 0)
            throw bad("This email already has an account");
        db.update("insert into users (email, password, seen_note) values (?,?, (select coalesce(max(id), 0) from notes))",
                email, encoder.encode(body.password()));
        return login(body, request);
    }

    @PostMapping("/login")
    Map<String, Object> login(@RequestBody Login body, HttpServletRequest request) {
        String email = clean(body.email());
        limit("login:" + email, 10);
        List<Map<String, Object>> rows = db.queryForList("select * from users where email = ?", email);
        if (rows.isEmpty() || body.password() == null || !encoder.matches(body.password(), (String) rows.get(0).get("password")))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Wrong email or password");
        attempts.remove("login:" + email);
        HttpSession session = request.getSession(true);
        request.changeSessionId();
        session.setAttribute("uid", rows.get(0).get("id"));
        session.setAttribute("version", rows.get(0).get("version"));
        return Map.of("admin", rows.get(0).get("admin"));
    }

    @PostMapping("/logout")
    void logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) session.invalidate();
    }

    @PostMapping("/forgot")
    Map<String, String> forgot(@RequestBody Forgot body) {
        String email = clean(body.email());
        limit("forgot:" + email, 3);
        List<Long> ids = db.queryForList("select id from users where email = ?", Long.class, email);
        if (!ids.isEmpty()) {
            byte[] bytes = new byte[32];
            new SecureRandom().nextBytes(bytes);
            String token = HexFormat.of().formatHex(bytes);
            db.update("delete from resets where user_id = ?", ids.get(0));
            db.update("insert into resets values (?,?,?)", hash(token), ids.get(0),
                    Timestamp.from(Instant.now().plusSeconds(1800)));
            send(email, baseUrl + "/reset.html?token=" + token + ("admin".equals(body.from()) ? "&from=admin" : ""));
        }
        return Map.of("message", "If that email has an account, a reset link has been sent.");
    }

    @PostMapping("/reset")
    void reset(@RequestBody Reset body) {
        checkPassword(body.password());
        String token = hash(String.valueOf(body.token()));
        List<Long> ids = db.queryForList("select user_id from resets where token = ? and expires > ?", Long.class,
                token, Timestamp.from(Instant.now()));
        // delete returns 1 only once, so a link cannot be used twice
        if (ids.isEmpty() || db.update("delete from resets where token = ?", token) != 1)
            throw bad("This reset link is old or already used");
        db.update("update users set password = ?, version = version + 1 where id = ?",
                encoder.encode(body.password()), ids.get(0));
    }

    private void send(String to, String link) {
        if (mailHost.isBlank()) {
            log.warn("MAIL_HOST not set. Password reset link for {}: {}", to, link);
            return;
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(mailFrom);
        message.setTo(to);
        message.setSubject("Sri Ram Mobile password reset");
        message.setText("Open this link within 30 minutes to set a new password:\n" + link);
        try {
            mail.getObject().send(message);
        } catch (Exception e) {
            log.error("Could not send reset email", e);
        }
    }

    private void limit(String key, int max) {
        long now = System.currentTimeMillis();
        long[] entry = attempts.compute(key, (k, v) ->
                v == null || now - v[1] > 900_000 ? new long[] {1, now} : new long[] {v[0] + 1, v[1]});
        if (entry[0] > max) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many tries. Wait 15 minutes");
    }

    private static void checkPassword(String password) {
        if (password == null || password.length() < 8 || password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw bad("Password must be 8 to 72 characters");
    }

    private static String clean(String email) {
        return email == null ? "" : email.trim().toLowerCase();
    }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
