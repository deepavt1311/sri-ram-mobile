package com.sriram;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Notifications, wishlist, and ratings and reviews. */
@RestController
@RequestMapping("/api")
class ExtraController {
    record Review(int rating, String body) {}

    private final JdbcTemplate db;
    private final Auth auth;

    ExtraController(JdbcTemplate db, Auth auth) {
        this.db = db;
        this.auth = auth;
    }

    @GetMapping("/notifications")
    Map<String, Object> notifications(HttpServletRequest request) {
        long user = auth.require(request).id();
        String visible = " from notes n join products p on p.id = n.product_id where p.active";
        Integer unread = db.queryForObject("select count(*)" + visible
                + " and n.id > (select coalesce(seen_note, 0) from users where id = ?)", Integer.class, user);
        List<Map<String, Object>> items = db.queryForList("select n.id, n.product_id, n.message" + visible
                + " order by n.id desc limit 20");
        return Map.of("unread", unread, "items", items);
    }

    @PostMapping("/notifications/read")
    void read(HttpServletRequest request) {
        db.update("update users set seen_note = (select coalesce(max(id), 0) from notes) where id = ?",
                auth.require(request).id());
    }

    @GetMapping("/wishlist")
    List<Long> wishlist(HttpServletRequest request) {
        return db.queryForList("select product_id from wishlist where user_id = ?", Long.class, auth.require(request).id());
    }

    @PostMapping("/wishlist/{product}")
    void add(@PathVariable long product, HttpServletRequest request) {
        db.update("merge into wishlist (user_id, product_id) key (user_id, product_id) values (?, ?)",
                auth.require(request).id(), product);
    }

    @DeleteMapping("/wishlist/{product}")
    void remove(@PathVariable long product, HttpServletRequest request) {
        db.update("delete from wishlist where user_id = ? and product_id = ?", auth.require(request).id(), product);
    }

    @GetMapping("/reviews/{product}")
    List<Map<String, Object>> reviews(@PathVariable long product) {
        // only the first two letters of the email are shown
        return db.queryForList("select r.rating, r.body, concat(left(u.email, 2), '***') as name "
                + "from reviews r join users u on u.id = r.user_id where r.product_id = ?", product);
    }

    /** Only a customer whose order with this product was delivered can review it. */
    @PostMapping("/reviews/{product}")
    void review(@PathVariable long product, @RequestBody Review review, HttpServletRequest request) {
        long user = auth.require(request).id();
        if (review.rating() < 1 || review.rating() > 5 || (review.body() != null && review.body().length() > 500))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Give 1 to 5 stars and up to 500 characters");
        Integer bought = db.queryForObject("select count(*) from orders where user_id = ? and status = 'Delivered' "
                + "and cast(items as varchar) like ?", Integer.class, user, "%\"id\":" + product + ",%");
        Integer bought2 = db.queryForObject("select count(*) from orders where user_id = ? and status = 'Delivered' "
                + "and cast(items as varchar) like ?", Integer.class, user, "%\"id\":" + product + "}%");
        if (bought + bought2 == 0)
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can review after this product is delivered to you");
        db.update("merge into reviews (user_id, product_id, rating, body) key (user_id, product_id) values (?,?,?,?)",
                user, product, review.rating(), review.body());
    }
}
