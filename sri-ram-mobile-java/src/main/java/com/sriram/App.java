package com.sriram;

import java.nio.file.Path;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@SpringBootApplication
public class App implements WebMvcConfigurer {
    public static void main(String[] args) {
        SpringApplication.run(App.class, args);
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/uploads/**")
                .addResourceLocations(Path.of("data", "uploads").toAbsolutePath().toUri().toString() + "/");
    }

    @Bean
    BCryptPasswordEncoder encoder() {
        return new BCryptPasswordEncoder();
    }

    /** First start: shop row, sample products and the admin account. */
    @Bean
    ApplicationRunner seed(JdbcTemplate db, BCryptPasswordEncoder encoder,
                           @Value("${app.admin-email}") String email,
                           @Value("${app.admin-password}") String password) {
        return args -> {
            if (db.queryForObject("select count(*) from shop", Integer.class) == 0) {
                db.update("insert into shop (id) values (1)");
                String sql = "insert into products (name, brand, category, price, stock) values (?,?,?,?,?)";
                db.update(sql, "Galaxy Nova 5G (8GB/128GB)", "Samsung", "Mobiles", 18999, 25);
                db.update(sql, "Pixel Lite 8 (8GB/256GB)", "Google", "Mobiles", 42999, 12);
                db.update(sql, "Redmi Power 13 (6GB/128GB)", "Xiaomi", "Mobiles", 12499, 40);
            }
            if (!email.isBlank() && password.length() >= 8) {
                String id = email.trim().toLowerCase();
                db.update("update users set admin = false where email <> ?", id);
                if (db.queryForObject("select count(*) from users where email = ?", Integer.class, id) == 0) {
                    db.update("insert into users (email, password, admin) values (?,?,true)", id, encoder.encode(password));
                } else {
                    db.update("update users set admin = true where email = ?", id);
                }
            }
        };
    }
}

@RestControllerAdvice
class Errors {
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> handle(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("error", String.valueOf(e.getReason())));
    }
}
