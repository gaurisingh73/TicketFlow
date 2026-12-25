#!/usr/bin/env python3
"""Run against a disposable TicketFlow stack. Creates users and consumes two demo seats."""
import concurrent.futures
import json
import os
import time
import uuid
import urllib.request
import urllib.error

BASE = os.getenv("TICKETFLOW_URL", "http://localhost:8080")
# Direct service endpoints can be set for a Maven/local launch without nginx.
USERS = os.getenv("USERS_URL", BASE)
BOOKING = os.getenv("BOOKING_URL", BASE)
NOTIFICATIONS = os.getenv("NOTIFICATIONS_URL", BASE)

def request(base, path, body=None, token=None, key=None):
    headers = {"Content-Type": "application/json"}
    if token: headers["Authorization"] = "Bearer " + token
    if key: headers["Idempotency-Key"] = key
    req = urllib.request.Request(base + "/api" + path, data=None if body is None else json.dumps(body).encode(), headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=12) as res:
            return res.status, json.loads(res.read() or "null")
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read() or "null")

def expect(code, result):
    status, body = result
    assert status == code, (status, body)
    return body

def wait_until(fn, predicate, timeout=60):
    start = time.monotonic()
    while time.monotonic()-start < timeout:
        value = fn()
        if predicate(value): return value
        time.sleep(.5)
    raise AssertionError("Timed out waiting for state: " + str(value))

def register():
    return expect(201,request(USERS,"/users",{"name":"Smoke Tester","email":str(uuid.uuid4())+"@example.test","password":"DemoPass123!"}))["token"]

def reserve(token, seat, mode, key):
    return request(BOOKING,"/bookings",{"seatId":seat,"paymentMode":mode},token,key)

def status(token, booking):
    return expect(200,request(BOOKING,"/bookings/"+booking["id"],token=token))

def main():
    token=register(); another=register()
    event=expect(200,request(BOOKING,"/events"))[0]
    def available():
        return [s["id"] for s in expect(200,request(BOOKING,f"/events/{event['id']}/seats")) if s["status"]=="AVAILABLE"]
    seats=available(); assert len(seats)>=3, "Need at least 3 available seats"
    key=str(uuid.uuid4())
    created=expect(202,reserve(token,seats[0],"APPROVE",key))
    assert expect(202,reserve(token,seats[0],"APPROVE",key))["id"]==created["id"]
    wait_until(lambda:status(token,created),lambda b:b["status"]=="CONFIRMED")
    assert status(token,created)["status"]=="CONFIRMED"
    expect(404,request(BOOKING,"/bookings/"+created["id"],token=another))
    assert expect(200,request(BOOKING,"/bookings/"+created["id"]+"/audit",token=token))[-1]["action"]=="CONFIRMED"
    print("PASS: approved payment, idempotent replay, booking ownership, audit")
    failed=expect(202,reserve(token,seats[1],"DECLINE",str(uuid.uuid4())))
    wait_until(lambda:status(token,failed),lambda b:b["status"]=="FAILED")
    assert seats[1] in available()
    print("PASS: declined payment releases seat")
    with concurrent.futures.ThreadPoolExecutor(max_workers=16) as pool:
        responses=list(pool.map(lambda _:reserve(token,seats[2],"APPROVE",str(uuid.uuid4())),range(16)))
    assert sum(r[0]==202 for r in responses)==1,responses
    assert sum(r[0]==409 for r in responses)==15,responses
    winner=next(r[1] for r in responses if r[0]==202)
    wait_until(lambda:status(token,winner),lambda b:b["status"]=="CONFIRMED")
    print("PASS: one winner from 16 concurrent attempts")
    notes=wait_until(lambda:expect(200,request(NOTIFICATIONS,"/notifications",token=token)),
        lambda notes:{created["id"],failed["id"],winner["id"]}.issubset({n["bookingId"] for n in notes}))
    print("PASS: Kafka notification delivery")
    print("ALL SMOKE CHECKS PASSED")

if __name__=="__main__":main()
