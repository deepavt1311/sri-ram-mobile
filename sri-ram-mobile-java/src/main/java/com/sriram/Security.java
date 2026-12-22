package com.sriram;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.server.ResponseStatusException;

/** Who is logged in. Read from the database each time, so a password reset ends old sessions. */
@Component
class Auth {
    record User(long id, String email, boolean admin, int version) {}

    private final JdbcTemplate db;

    Auth(JdbcTemplate db) {
        this.db = db;
    }

    User current(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("uid") == null) return null;
        List<User> found = db.query("select * from users where id = ?",
                (r, n) -> new User(r.getLong("id"), r.getString("email"), r.getBoolean("admin"), r.getInt("version")),
                session.getAttribute("uid"));
        if (found.isEmpty() || !Integer.valueOf(found.get(0).version()).equals(session.getAttribute("version"))) return null;
        return found.get(0);
    }

    User require(HttpServletRequest request) {
        User user = current(request);
        if (user == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Please login");
        return user;
    }
}

/** Protects /api/admin/** and blocks cross-site form posts. */
@Component
class ApiFilter extends OncePerRequestFilter {
    private final Auth auth;

    ApiFilter(Auth auth) {
        this.auth = auth;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setHeader("X-Content-Type-Options", "nosniff");
        String path = request.getServletPath();
        if (path.startsWith("/api/")) {
            if (!request.getMethod().equals("GET") && !"fetch".equals(request.getHeader("X-Requested-With"))) {
                deny(response, 403, "Request blocked");
                return;
            }
            if (path.startsWith("/api/admin")) {
                Auth.User user = auth.current(request);
                if (user == null || !user.admin()) {
                    deny(response, user == null ? 401 : 403, "Admin only");
                    return;
                }
            }
        }
        chain.doFilter(request, response);
    }

    private void deny(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"" + message + "\"}");
    }
}
