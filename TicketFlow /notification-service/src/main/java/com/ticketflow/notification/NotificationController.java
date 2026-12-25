package com.ticketflow.notification;
import com.ticketflow.common.IdentityClient;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    private final NotificationService notifications;
    private final IdentityClient identity;
    public NotificationController(NotificationService notifications,IdentityClient identity){this.notifications=notifications;this.identity=identity;}
    @GetMapping
    List<NotificationService.Notification> list(@RequestHeader(value="Authorization",required=false) String token) {
        return notifications.list(identity.authenticate(token));
    }
}
