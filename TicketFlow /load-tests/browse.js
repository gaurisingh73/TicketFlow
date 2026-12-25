// Browse throughput benchmark; raise VUS gradually only on your own environment.
import http from 'k6/http';
import { check, sleep } from 'k6';
const url=__ENV.BASE_URL||'http://localhost:8080';
export const options={vus:Number(__ENV.VUS||50),duration:__ENV.DURATION||'30s',
 thresholds:{http_req_failed:['rate<0.01'],http_req_duration:['p(95)<1000']}};
export default function(){
 const events=http.get(url+'/api/events');
 check(events,{'events OK':r=>r.status===200});
 if(events.status===200&&events.json().length){const seats=http.get(url+'/api/events/'+events.json()[0].id+'/seats');check(seats,{'seats OK':r=>r.status===200});}
 sleep(1);
}
