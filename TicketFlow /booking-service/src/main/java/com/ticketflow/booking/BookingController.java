package com.ticketflow.booking;
import com.ticketflow.common.IdentityClient;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class BookingController {
    private final BookingRepository repo;
    private final BookingService bookings;
    private final IdentityClient identity;
    public BookingController(BookingRepository repo, BookingService bookings, IdentityClient identity) {
        this.repo=repo; this.bookings=bookings; this.identity=identity;
    }
    record ReserveRequest(long seatId,String paymentMode) {}
    @GetMapping("/events") List<BookingRepository.Event> events(){ return repo.events(); }
    @GetMapping("/events/{id}/seats") List<BookingRepository.Seat> seats(@PathVariable long id){ return repo.seats(id); }
    @PostMapping("/bookings") @ResponseStatus(HttpStatus.ACCEPTED)
    BookingRepository.Booking reserve(@RequestHeader(value="Authorization",required=false) String token,
            @RequestHeader(value="Idempotency-Key",required=false) String key,@RequestBody ReserveRequest req){
        return bookings.reserve(identity.authenticate(token),req.seatId(),key,req.paymentMode());
    }
    @GetMapping("/bookings") List<BookingRepository.Booking> bookings(@RequestHeader(value="Authorization",required=false) String token){
        return repo.byUser(identity.authenticate(token));
    }
    @GetMapping("/bookings/{id}") BookingRepository.Booking booking(@RequestHeader(value="Authorization",required=false) String token,@PathVariable UUID id){
        return repo.owned(identity.authenticate(token),id);
    }
    @GetMapping("/bookings/{id}/audit") List<BookingRepository.Audit> audit(@RequestHeader(value="Authorization",required=false) String token,@PathVariable UUID id){
        return repo.audit(identity.authenticate(token),id);
    }
}
