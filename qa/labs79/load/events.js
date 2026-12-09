import http from 'k6/http';
import {check} from 'k6';
export const options={vus:3,duration:'10s',thresholds:{http_req_failed:['rate<0.01'],http_req_duration:['p(95)<500'],checks:['rate==1']}};
const base=__ENV.QA_API_URL||'http://api:8000';
if(base!=='http://api:8000')throw new Error('Load test must target the isolated labs79 API service');
export function setup(){
  const username='load_'+Date.now();
  const response=http.post(base+'/api/auth/register',JSON.stringify({username,password:'Disposable-load-password-79!'}),{headers:{'Content-Type':'application/json'}});
  if(response.status!==201)throw new Error('Fixture registration failed');
  return {token:response.json('access_token')};
}
export default function(data){const response=http.get(base+'/api/events',{headers:{Authorization:'Bearer '+data.token}});check(response,{'200 events list':r=>r.status===200,'JSON list':r=>Array.isArray(r.json())});}
export function handleSummary(data){return {'/artifacts/k6-summary.json':JSON.stringify(data,null,2)};}
