INSERT INTO events(title,category,venue,event_time,price_cents) VALUES
('Indie Nights Live','Music','The Open Air Arena, Chandigarh',now()+interval '14 days',149900),
('Future Tech Summit','Conference','Convention Centre, Mohali',now()+interval '21 days',99900),
('The Laugh Room','Comedy','City Auditorium, Chandigarh',now()+interval '28 days',79900);
INSERT INTO seats(event_id,seat_number)
SELECT e.id, chr(65+r)::text || c FROM events e CROSS JOIN generate_series(0,7) r CROSS JOIN generate_series(1,12) c;
