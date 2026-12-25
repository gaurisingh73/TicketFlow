package com.ticketflow.booking;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BookingService {
    private final BookingRepository repo;
    private final BookingTransactions transactions;
    private final RedisSeatLock locks;
    public BookingService(BookingRepository repo, BookingTransactions transactions, RedisSeatLock locks) {
        this.repo=repo; this.transactions=transactions; this.locks=locks;
    }
    public BookingRepository.Booking reserve(UUID user,long seat,String key,String mode) {
        if(seat<=0 || key==null || key.isBlank() || key.length()>128 || !("APPROVE".equals(mode)||"DECLINE".equals(mode)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Provide a seat ID, Idempotency-Key (1–128 chars) and APPROVE or DECLINE payment mode");
        var previous=repo.byKey(user,key);
        if(previous.isPresent()) return BookingTransactions.replay(previous.get(),seat,mode);
        return locks.withLock(seat,()->transactions.reserve(user,seat,key,mode));
    }
}
