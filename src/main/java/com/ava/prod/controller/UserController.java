package com.ava.prod.controller;

import com.ava.prod.repository.UserRepository;
import com.ava.prod.security.AuthService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletResponse;
import java.io.File;
import java.util.*;

/**
 * UserController — REST endpoints for user management.
 *
 * SonarQube findings:
 *   BLOCKER  : xss                          (line 44)
 *   BLOCKER  : path-traversal               (line 62)
 *   CRITICAL : missing-authorization        (lines 35, 44, 62, 80)
 *   CRITICAL : null-dereference             (line 80)
 *   MAJOR    : sensitive-data-exposure      (line 94)
 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private static final Logger log = LogManager.getLogger(UserController.class);

    @Autowired private UserRepository userRepo;
    @Autowired private AuthService authService;

    // CRITICAL: Missing authorization — any caller can list all users
    @GetMapping
    public ResponseEntity<?> getAllUsers() {
        return ResponseEntity.ok(userRepo.searchUsers("", "username"));
    }

    // BLOCKER: XSS — search term reflected back unescaped in HTML response
    @GetMapping("/search")
    public void searchUsers(@RequestParam String q, HttpServletResponse resp) throws Exception {
        List<Map<String, Object>> results = userRepo.searchUsers(q, "username");
        resp.setContentType("text/html");
        // VULNERABLE: q written directly to response — <script>alert(1)</script> executes
        resp.getWriter().write("<h2>Results for: " + q + "</h2>");
        resp.getWriter().write("<p>" + results.size() + " users found</p>");
    }

    // BLOCKER: Path traversal + CRITICAL: Missing auth — read any server file
    @GetMapping("/config")
    public ResponseEntity<String> getConfig(@RequestParam String file) {
        // No auth check + no path sanitisation = read /etc/passwd etc.
        String content = authService.readAuthConfig(file);
        return ResponseEntity.ok(content);
    }

    // CRITICAL: Missing auth + Null dereference
    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteUser(@PathVariable String id) {
        // No admin check, no ownership check — any user can delete any account
        userRepo.deleteUser(id);
        return ResponseEntity.ok("deleted");
    }

    // MAJOR: Sensitive data exposure — password hash returned in API response
    @GetMapping("/{id}")
    public ResponseEntity<?> getUser(@PathVariable Long id) {
        // Returns full user object including hashed password field
        return ResponseEntity.ok(userRepo.findById(id));
    }

    // BLOCKER: Unrestricted file upload — no type/size validation
    @PostMapping("/avatar")
    public ResponseEntity<String> uploadAvatar(
            @RequestParam String userId,
            @RequestParam MultipartFile file) {
        try {
            // No file type check — attacker can upload .jsp webshell
            // No size limit — can fill disk
            String uploadDir = "/var/ava/uploads/avatars/";
            file.transferTo(new File(uploadDir + file.getOriginalFilename()));
            return ResponseEntity.ok("uploaded");
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("upload failed");
        }
    }

    // MAJOR: Error details exposed — stack trace returned to client
    @ExceptionHandler(Exception.class)
    public ResponseEntity<String> handleError(Exception e) {
        // Exposes internal stack trace to external callers
        return ResponseEntity.internalServerError()
            .body("Error: " + e.getMessage() + "\n" + Arrays.toString(e.getStackTrace()));
    }
}
