import assert from 'node:assert/strict';
import vm from 'node:vm';
import fs from 'node:fs';
import {webcrypto} from 'node:crypto';
const app=fs.readFileSync('app.js','utf8'), connected=fs.readFileSync('connected.js','utf8');
const jobs=new Map();
const response=(data,status=200)=>({ok:status<400,status,json:async()=>data});
const clone=x=>structuredClone(x);
function snapshot(j,role){const s=clone(j);delete s.keys;delete s.mechanicInvite;delete s.ownerInvite;s.role=role;s.completionPin=role==='driver'?'1234':null;return s}
async function fetchMock(url,opt){
 const path=new URL(url).pathname;const k=opt.headers.Authorization.slice(7),body=opt.body?JSON.parse(opt.body):null;
 if(path==='/api/create'){assert.equal(body.safe,true);assert.equal(body.shareLocation,false);const j={id:body.id,revision:1,vehicle:body.vehicle,issue:body.issue,landmark:body.landmark,direction:body.direction,details:body.details,status:'requested',ownerRequired:body.ownerRequired,hasOwner:false,hasMechanic:false,driverLocation:null,mechanicLocation:null,quote:null,keys:{driver:k},mechanicInvite:body.mechanicInvite,ownerInvite:body.ownerInvite};jobs.set(j.id,j);return response(snapshot(j,'driver'))}
 const m=path.match(/^\/api\/job\/([a-f0-9]+)(?:\/(\w+))?$/);if(!m)return response({error:'Not found'},404);
 const j=jobs.get(m[1]);if(!j)return response({error:'Missing'},404);
 if(m[2]==='join'){if(body.role!=='mechanic'||body.invite!==j.mechanicInvite)return response({error:'Denied'},403);j.keys.mechanic=k;j.hasMechanic=true;j.mechanicName=body.name;j.revision++;return response(snapshot(j,'mechanic'))}
 const role=Object.keys(j.keys).find(r=>j.keys[r]===k);if(!role)return response({error:'Denied'},401);
 if(m[2]==='action'){if(body.action==='location'){assert.equal(body.consent,true);j[role+'Location']={...body.location,at:Date.now()}}
 else if(body.action==='stop-share'){j[role+'Location']=null}
 else {assert.equal(body.revision,j.revision);if(body.action==='accept'){assert.equal(role,'mechanic');j.status='accepted'}else if(body.action==='quote'){assert.equal(role,'mechanic');j.quote={visit:body.visit,labour:body.labour,parts:body.parts,total:body.visit+body.labour+body.parts};j.status='quote'}else if(body.action==='approve'){assert.equal(role,'driver');j.status='approved'}else if(body.action==='enroute')j.status='enroute';else if(body.action==='arrive')j.status='arrived';else if(body.action==='complete'){assert.equal(body.pin,'1234');j.status='completed';j.driverLocation=null;j.mechanicLocation=null}}
 j.revision++}
 return response(snapshot(j,role))
}
function session(role){
 const mem=new Map(),listeners={},page={innerHTML:'',addEventListener:(k,f)=>(listeners[k]??=[]).push(f)};let callback;
 const c={console,document:{body:{dataset:{role}},documentElement:{},hidden:false,activeElement:null,addEventListener(){},getElementById:id=>id==='app'?page:id==='toast'?{textContent:'',classList:{add(){},remove(){}}}:null},window:{addEventListener(){},scrollTo(){}},navigator:{geolocation:{watchPosition:cb=>{callback=cb;return 1},clearWatch(){}}},location:{protocol:'https:'},localStorage:{getItem:k=>mem.get(k)||null,setItem:(k,v)=>mem.set(k,v),removeItem:k=>mem.delete(k)},structuredClone,Date,Map,Set,crypto:webcrypto,fetch:fetchMock,AbortController,setInterval:()=>1,clearInterval(){},setTimeout:()=>1,clearTimeout(){},queueMicrotask:fn=>fn(),confirm:()=>true,FormData:class{constructor(form){this.data=form.data||{}}get(k){return this.data[k]??null}has(k){return k in this.data}getAll(k){return this.data[k]||[]}}};
 vm.createContext(c);vm.runInContext(app,c);vm.runInContext(connected,c);
 async function click(action){for(const l of listeners.click)await l({target:{closest:()=>({dataset:{action}})},preventDefault(){}})}
 async function submit(id,data){for(const l of listeners.submit)await l({target:{id,data},preventDefault(){}})}
 return {click,submit,page,run:(x)=>vm.runInContext(x,c),update:async(lat,lon)=>callback({coords:{latitude:lat,longitude:lon,accuracy:12}})}
}
const d=session('driver'),m=session('mechanic');
await d.click('set-lang:en');await m.click('set-lang:en');await d.click('nav:connected');await d.submit('live-create',{vehicle:'truck',issue:'tyre',landmark:'TEST ROUTE ONLY',safe:true});
assert.equal(d.run('liveJob.status'),'requested');const code=d.run("shareCode('mechanic')");
await m.click('nav:connected');await m.submit('live-join',{code,name:'Test mechanic'});assert.equal(m.run('liveJob.hasMechanic'),true);
await m.submit('live-accept',{});await m.submit('live-quote',{visit:'500',labour:'300',parts:'100'});await d.click('live:refresh');assert.equal(d.run('liveJob.quote.total'),900);
await d.click('live:approve');await m.click('live:refresh');assert.equal(m.run('liveJob.status'),'approved');
await m.click('live:enroute');await d.click('live:refresh');await d.click('live:gps-start');await d.update(30.0,76.0);await m.click('live:refresh');await m.click('live:gps-start');await m.update(30.001,76.001);await d.click('live:refresh');
assert.equal(d.run('liveJob.mechanicLocation.lat'),30.001);assert.match(d.page.innerHTML,/Live location/);
await d.click('live:map');assert.match(d.page.innerHTML,/live-pin mechanic/);
await d.click('live:gps-stop');await m.click('live:refresh');assert.equal(m.run('liveJob.driverLocation'),null);
await m.click('live:arrive');await d.click('live:refresh');assert.equal(d.run('liveJob.completionPin'),'1234');await m.submit('live-pin',{pin:'1234'});await d.click('live:refresh');assert.equal(d.run('liveJob.status'),'completed');assert.equal(d.run('liveJob.mechanicLocation'),null);await d.click('nav:history');assert.match(d.page.innerHTML,/Connected test jobs/);
console.log('Mock transport UI test passed: independent truck pairing, approve, location sharing both roles, map, stop, PIN, history.');
