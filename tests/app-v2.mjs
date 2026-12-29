import assert from 'node:assert/strict';
import vm from 'node:vm';
import fs from 'node:fs';
const code=fs.readFileSync('app.js','utf8');
function session(role,old=null){
 const mem=new Map(old?[['rathik_public_demo_v1',JSON.stringify(old)]]:[]), listeners={}, page={innerHTML:'',addEventListener:(k,f)=>listeners[k]=f};
 const c={console,document:{body:{dataset:{role}},documentElement:{},getElementById:id=>id==='app'?page:id==='toast'?{textContent:'',classList:{add(){},remove(){}}}:null},window:{addEventListener(){},scrollTo(){}},navigator:{},location:{protocol:'https:'},localStorage:{getItem:k=>mem.get(k)||null,setItem:(k,v)=>mem.set(k,v)},structuredClone,Date,Map,Set,setTimeout:()=>1,clearTimeout(){},confirm:()=>true,FormData:class{constructor(form){this.data=form.data||{}}get(k){return this.data[k]??null}getAll(k){return this.data[k]||[]}}};
 vm.createContext(c);vm.runInContext(code,c);
 const click=async action=>{await listeners.click({target:{closest:()=>({dataset:{action}})},preventDefault(){}})};
 const submit=(id,data)=>listeners.submit({target:{id,data},preventDefault(){}});
 const state=()=>JSON.parse(mem.get('rathik_public_demo_v1')||'null');
 return {page,click,submit,state}
}
const d=session('driver');
assert.match(d.page.innerHTML,/bottom-nav/);await d.click('set-lang:en');
await d.click('nav:profile');assert.match(d.page.innerHTML,/My profile/);
await d.click('nav:edit-profile');d.submit('profile-form',{name:'Demo Driver',phone:'',city:'Ambala'});
assert.equal(d.state().accounts.driver.name,'Demo Driver');assert.match(d.page.innerHTML,/Demo Driver/);
await d.click('nav:garage');await d.click('vehicle-add');d.submit('vehicle-form',{type:'truck',model:'Demo truck',registration:'PB00XX0000'});
assert.equal(d.state().garage.length,1);const vid=d.state().garage[0].id;assert.match(d.page.innerHTML,/Demo truck/);
await d.click('vehicle-use:'+vid);assert.match(d.page.innerHTML,/What is the problem/);
await d.click('issue:tyre');assert.match(d.page.innerHTML,/PB00XX0000/);
await d.click('nav:history');assert.match(d.page.innerHTML,/Service history/);await d.click('nav:home');assert.match(d.page.innerHTML,/Where are you/);
const saved=d.state();saved.tickets=[{id:'HA-1001',vehicleClass:'truck',issue:'tyre',location:'Sample area',vehicle:'Demo truck',status:'completed',quote:{callout:500,labour:400,parts:100},createdAt:'2026-12-29T00:00:00Z'}];
const m=session('mechanic',saved);
await m.click('nav:profile');await m.click('nav:services');m.submit('services-form',{area:'NH44 demo',radius:'35',callout:'800',labour:'550',vehicleTypes:['truck'],skills:['tyre']});
assert.equal(m.state().accounts.mechanic.radius,35);assert.equal(m.state().accounts.driver.name,'Demo Driver');
await m.click('nav:earnings');assert.match(m.page.innerHTML,/₹1,000/);await m.click('nav:history');await m.click('history-filter:completed');assert.match(m.page.innerHTML,/HA-1001/);
await m.click('history-open:HA-1001');await m.click('history-receipt:HA-1001');assert.match(m.page.innerHTML,/NOT AN INVOICE/);
await m.click('nav:settings');await m.click('set-lang:hi');assert.match(m.page.innerHTML,/सेटिंग्स/);
console.log('Driver profile, garage, request draft, mechanic services, earnings, history, receipt and language checks passed.');
