package com.sriram;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
class ShopController {
    record Item(long id, int qty) {}
    record NewOrder(List<Item> items, String name, String phone, String address, String pay) {}

    private final JdbcTemplate db;
    private final Auth auth;
    private final ObjectMapper json;

    ShopController(JdbcTemplate db, Auth auth, ObjectMapper json) {
        this.db = db;
        this.auth = auth;
        this.json = json;
    }

    @GetMapping("/shop")
    Map<String, Object> shop() {
        return db.queryForMap("select * from shop where id = 1");
    }

    @GetMapping("/products")
    List<Map<String, Object>> products() {
        return db.queryForList("select p.*, (select round(avg(cast(r.rating as double)), 1) from reviews r where r.product_id = p.id) as rating, "
                + "(select count(*) from reviews r where r.product_id = p.id) as review_count "
                + "from products p where p.active order by p.id");
    }

    @GetMapping("/slides")
    List<Map<String, Object>> slides() {
        return db.queryForList("select * from slides order by id");
    }

    @GetMapping("/orders")
    List<Map<String, Object>> myOrders(HttpServletRequest request) {
        return withItems(db.queryForList("select * from orders where user_id = ? order by id desc", auth.require(request).id()));
    }

    /** Prices and stock come from the database, never from the browser. All or nothing. */
    @PostMapping("/orders")
    @Transactional
    Map<String, Object> place(@RequestBody NewOrder order, HttpServletRequest request) throws Exception {
        Auth.User user = auth.require(request);
        if (order.items() == null || order.items().isEmpty() || order.items().size() > 50) throw bad("Cart is empty");
        if (order.name() == null || order.name().isBlank() || order.name().length() > 80
                || order.phone() == null || !order.phone().matches("\\d{10}")
                || order.address() == null || order.address().isBlank() || order.address().length() > 400
                || !("Cash on Delivery".equals(order.pay()) || "UPI".equals(order.pay()))) throw bad("Check your details");
        List<Map<String, Object>> lines = new ArrayList<>();
        long total = 0;
        for (Item item : order.items()) {
            if (item.qty() < 1 || item.qty() > 20) throw bad("Quantity must be 1 to 20");
            int updated = db.update("update products set stock = stock - ? where id = ? and active and stock >= ?",
                    item.qty(), item.id(), item.qty());
            if (updated != 1) throw bad("An item is out of stock or not available");
            Map<String, Object> product = db.queryForMap("select name, price from products where id = ?", item.id());
            int price = ((Number) product.get("price")).intValue();
            lines.add(Map.of("id", item.id(), "name", product.get("name"), "qty", item.qty(), "price", price));
            total += (long) price * item.qty();
        }
        String items = json.writeValueAsString(lines);
        long sum = total;
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        db.update(connection -> {
            var statement = connection.prepareStatement(
                    "insert into orders (user_id, name, phone, address, pay, items, total, status) values (?,?,?,?,?,?,?,'New')",
                    new String[] {"id"});
            Object[] values = {user.id(), order.name(), order.phone(), order.address(), order.pay(), items, sum};
            for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
            return statement;
        }, key);
        return Map.of("id", key.getKey().longValue());
    }

    @Transactional
    public void changeStatus(long id, String status) {
        List<Map<String, Object>> found = db.queryForList("select * from orders where id = ? for update", id);
        if (found.isEmpty()) throw bad("Order not found");
        var order = withItems(found).get(0);
        boolean was = "Cancelled".equals(order.get("status")), now = "Cancelled".equals(status);
        if (was != now) {
            for (var item : (com.fasterxml.jackson.databind.JsonNode) order.get("items")) {
                int change = now ? item.get("qty").asInt() : -item.get("qty").asInt();
                int updated = db.update("update products set stock = stock + ? where id = ? and stock + ? >= 0",
                        change, item.get("id").asLong(), change);
                if (updated == 0 && !now) throw bad("Not enough stock to restore this order");
            }
        }
        db.update("update orders set status = ? where id = ?", status, id);
    }

    @PostMapping("/orders/{id}/cancel")
    @Transactional
    public void cancel(@PathVariable long id, HttpServletRequest request) {
        long userId = auth.require(request).id();
        List<String> status = db.queryForList("select status from orders where id = ? and user_id = ? for update",
                String.class, id, userId);
        if (status.isEmpty() || !"New".equals(status.get(0))) throw bad("Only a new order can be cancelled");
        changeStatus(id, "Cancelled");
    }

    public List<Map<String, Object>> withItems(List<Map<String, Object>> rows) {
        return rows.stream().map(row -> {
            Map<String, Object> copy = new LinkedHashMap<>(row);
            try {
                Object items = row.get("items");
                String text = items instanceof java.sql.Clob c ? c.getSubString(1, (int) c.length()) : (String) items;
                copy.put("items", json.readTree(text));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return copy;
        }).toList();
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
