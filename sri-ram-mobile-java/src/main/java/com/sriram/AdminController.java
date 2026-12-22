package com.sriram;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/** Every URL here is protected by ApiFilter: admin accounts only. */
@RestController
@RequestMapping("/api/admin")
class AdminController {
    record Status(String status) {}
    record WhatsApp(String whatsapp) {}

    private static final Set<String> IMAGES = Set.of("png", "jpg", "jpeg", "webp");
    private static final Set<String> VIDEOS = Set.of("mp4", "webm");

    private final JdbcTemplate db;
    private final ShopController shop;

    AdminController(JdbcTemplate db, ShopController shop) {
        this.db = db;
        this.shop = shop;
    }

    @GetMapping("/products")
    List<Map<String, Object>> products() {
        return db.queryForList("select * from products order by id");
    }

    @PostMapping("/products")
    void save(@RequestParam(required = false) Long id, @RequestParam String name, @RequestParam String brand,
              @RequestParam String category, @RequestParam int price, @RequestParam int stock,
              @RequestParam(defaultValue = "false") boolean active,
              @RequestParam(required = false) MultipartFile photo,
              @RequestParam(required = false) Integer mrp,
              @RequestParam(defaultValue = "") String description) throws IOException {
        if (name.isBlank() || brand.isBlank() || category.isBlank() || price < 1 || stock < 0
                || name.length() > 200 || brand.length() > 80 || category.length() > 80) throw bad("Check the product details");
        String image = photo == null || photo.isEmpty() ? null : store(photo, IMAGES);
        if (description.length() > 2000 || (mrp != null && mrp < price)) throw bad("MRP must not be lower than the price");
        if (id == null) {
            db.update("insert into products (name, brand, category, price, stock, active, image_url, mrp, description) "
                    + "values (?,?,?,?,?,?,?,?,?)", name, brand, category, price, stock, active, image, mrp, description);
            if (active) {
                db.update("insert into notes (product_id, message) select max(id), ? from products",
                        "New arrival: " + name + " at Rs. " + price);
            }
        } else {
            db.update("update products set name=?, brand=?, category=?, price=?, stock=?, active=?, mrp=?, description=?, "
                    + "image_url=coalesce(?, image_url) where id=?",
                    name, brand, category, price, stock, active, mrp, description, image, id);
        }
    }

    @DeleteMapping("/products/{id}")
    void deleteProduct(@PathVariable long id) {
        db.update("delete from products where id = ?", id);
        db.update("delete from notes where product_id = ?", id);
        db.update("delete from wishlist where product_id = ?", id);
        db.update("delete from reviews where product_id = ?", id);
    }

    @GetMapping("/orders")
    List<Map<String, Object>> orders() {
        return shop.withItems(db.queryForList("select * from orders order by id desc"));
    }

    /** Cancelling returns items to stock; un-cancelling takes them again. */
    @PutMapping("/orders/{id}")
    @Transactional
    void status(@PathVariable long id, @RequestBody Status body) {
        if (body.status() == null || !Set.of("New", "Shipped", "Delivered", "Cancelled").contains(body.status()))
            throw bad("Unknown status");
        shop.changeStatus(id, body.status());
    }

    @PostMapping("/slides")
    void addSlide(@RequestParam(defaultValue = "") String title, @RequestParam MultipartFile file) throws IOException {
        boolean video = VIDEOS.contains(extension(file));
        String url = store(file, video ? VIDEOS : IMAGES);
        db.update("insert into slides (title, url, kind) values (?,?,?)", title, url, video ? "video" : "image");
    }

    @DeleteMapping("/slides/{id}")
    void deleteSlide(@PathVariable long id) {
        db.update("delete from slides where id = ?", id);
    }

    @PostMapping("/logo")
    Map<String, String> logo(@RequestParam MultipartFile logo) throws IOException {
        String url = store(logo, IMAGES);
        db.update("update shop set logo_url = ? where id = 1", url);
        return Map.of("logo_url", url);
    }

    @DeleteMapping("/logo")
    void removeLogo() {
        db.update("update shop set logo_url = '' where id = 1");
    }

    @PutMapping("/whatsapp")
    void whatsapp(@RequestBody WhatsApp body) {
        if (body.whatsapp() == null || !body.whatsapp().matches("91\\d{10}")) throw bad("Use 91 and the 10 digit number");
        db.update("update shop set whatsapp = ? where id = 1", body.whatsapp());
    }

    private static String extension(MultipartFile file) {
        String name = String.valueOf(file.getOriginalFilename());
        return name.substring(name.lastIndexOf('.') + 1).toLowerCase();
    }

    private static String store(MultipartFile file, Set<String> allowed) throws IOException {
        String extension = extension(file);
        if (file.isEmpty() || !allowed.contains(extension)) throw bad("Allowed file types: " + String.join(", ", allowed));
        Path folder = Path.of("data", "uploads").toAbsolutePath();
        Files.createDirectories(folder);
        String name = UUID.randomUUID() + "." + extension;
        file.transferTo(folder.resolve(name));
        return "/uploads/" + name;
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
