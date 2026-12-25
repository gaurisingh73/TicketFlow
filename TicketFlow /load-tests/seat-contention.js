// Run against a disposable environment. Reserve a single available seat exactly once.
import http from 'k6/http';
import { check } from 'k6';
import { Counter } from 'k6/metrics';
const url = __ENV.BASE_URL || 'http://localhost:8080';
const vus = Number(__ENV.VUS || 50);
const winners = new Counter('booking_winners');
export const options = {
  scenarios: { contention: {executor:'per-vu-iterations',vus,iterations:1,maxDuration:'2m'} },
  thresholds: { checks:['rate==1'], booking_winners:['count==1'], http_req_duration:['p(95)<3000'] }
};
export function setup(){
  const register=http.post(url+'/api/users',JSON.stringify({name:'Load tester',email:'load-'+Date.now()+'@example.test',password:'DemoLoad123!'}),{headers:{'Content-Type':'application/json'}});
  if(register.status!==201)throw new Error('Cannot register: '+register.status);
  const token=register.json('token');
  const event=http.get(url+'/api/events').json()[0];
  const seat=http.get(url+'/api/events/'+event.id+'/seats').json().find(s=>s.status==='AVAILABLE');
  if(!seat)throw new Error('No seats available');
  return {token,seat:seat.id,run:Date.now()};
}
export default function(data){
  const res=http.post(url+'/api/bookings',JSON.stringify({seatId:data.seat,paymentMode:'APPROVE'}),{
    headers:{'Content-Type':'application/json','Authorization':'Bearer '+data.token,'Idempotency-Key':data.run+'-'+__VU}
  });
  winners.add(res.status===202?1:0);
  check(res,{'accepted or conflict':r=>r.status===202||r.status===409});
}
