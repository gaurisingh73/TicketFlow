package com.ticketflow.user;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;

@RestController
@RequestMapping("/api/users")
public class UserController {
    private final UserService service;
    public UserController(UserService service) { this.service = service; }
    record Credentials(String name, String email, String password) {}
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    UserService.Session register(@RequestBody Credentials data) {
        return service.register(data.name(), data.email(), data.password());
    }
    @PostMapping("/login")
    UserService.Session login(@RequestBody Credentials data) {
        return service.login(data.email(), data.password());
    }
    @PostMapping("/logout") @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@RequestHeader(value="Authorization", required=false) String header) {
        if (header != null && header.startsWith("Bearer ") && header.length() <= 256) service.logout(header.substring(7));
    }
}
