
'use strict';
// Isolated authenticated pilot; no public job listings or real dispatch.
const CONNECTED_API='https://rathik-paired-sync-test.weedyjoy257.chatgpt.site';
const liveKey='rathik_connected_v2_'+fixedRole;
let liveSession;try{liveSession=JSON.parse(localStorage.getItem(liveKey)||'null')}catch{}
let liveJob=null,liveBusy=false,liveError='',liveEntered=false,livePoll=null,liveSharing=false,watchId=null,lastSent=0,liveMapOpen=false,liveLastSync=0,liveInput={vehicle:'truck',issue:'tyre',landmark:'',direction:'',details:'',size:'',safe:false,ownerRequired:false,code:''};
const liveRole=fixedRole==='fleet'?'owner':fixedRole;
const secureHex=n=>Array.from(crypto.getRandomValues(new Uint8Array(n)),b=>b.toString(16).padStart(2,'0')).join('');
const setLiveSession=s=>{liveSession=s;try{if(s)localStorage.setItem(liveKey,JSON.stringify(s));else localStorage.removeItem(liveKey)}catch{}};
const liveText=(en,hi)=>t(en,hi);
const liveBtn=(en,hi,a,ico='check',cls='primary wide')=>B(en,hi,'live:'+a,ico,cls);
function liveRender(){if(view==='connected')render()}
const liveHistoryKey='rathik_live_history_v2_'+fixedRole;
function getConnectedHistory(){try{return JSON.parse(localStorage.getItem(liveHistoryKey)||'[]')}catch{return []}}
function saveConnectedHistory(j){const rows=getConnectedHistory();const rec={id:j.id,vehicle:j.vehicle,issue:j.issue,status:j.status,quote:j.quote||null};const i=rows.findIndex(x=>x.id===j.id);if(i>=0&&JSON.stringify(rows[i])===JSON.stringify(rec))return;if(i>=0)rows.splice(i,1);rows.unshift(rec);try{localStorage.setItem(liveHistoryKey,JSON.stringify(rows.slice(0,50)))}catch{}}
function connectedHistoryView(){const rows=getConnectedHistory().filter(j=>historyFilter==='all'||historyFilter==='active'&&!['completed','cancelled'].includes(j.status)||historyFilter===j.status);if(!rows.length)return '';return '<h2 class="history-title">'+t('Connected test jobs','कनेक्टेड टेस्ट काम')+'</h2>'+rows.map(j=>card('<strong>'+esc(vlabel(j.vehicle))+' · '+esc(label(j.issue))+'</strong><div class="history-meta"><span class="status-pill">'+esc(statusLabel(j.status))+'</span><strong>'+(j.quote?money(j.quote.total??(j.quote.visit+j.quote.labour+j.quote.parts)):t('No estimate','खर्च नहीं'))+'</strong></div><small>'+t('Paired test • no payment','जोड़ा टेस्ट • भुगतान नहीं')+' #'+esc(j.id.slice(-6))+'</small>')).join('')}
function clearConnectedLocal(){void stopLiveLocation(true);setLiveSession(null);liveJob=null;try{localStorage.removeItem(liveHistoryKey)}catch{}}
function normalizeJob(x){const j=x?.job??x;if(!j?.id||!Number.isInteger(j.revision))throw Error(t('Unexpected server response.','सर्वर से गलत जवाब मिला।'));saveConnectedHistory(j);return j}
async function liveFetch(path,session,method='GET',body=null){
 if(!CONNECTED_API.startsWith('https://'))throw Error(t('Connected service is not configured.','कनेक्टेड सेवा अभी उपलब्ध नहीं है।'));
 const c=new AbortController(),h=setTimeout(()=>c.abort(),10000);
 try{const opt={method,headers:{Authorization:'Bearer '+session.token},cache:'no-store',credentials:'omit',signal:c.signal};if(body!==null){opt.headers['Content-Type']='application/json';opt.body=JSON.stringify(body)}
 const r=await fetch(CONNECTED_API+path,opt);let data;try{data=await r.json()}catch{data={error:'Server unavailable'}}
 if(!r.ok){const er=Error(r.status===409?t('Job changed on the other phone. Refresh and try again.','दूसरे फोन पर काम बदल गया। दोबारा कोशिश करें।'):String(data.error||'Server error').slice(0,160));er.status=r.status;throw er}
 return data
 }finally{clearTimeout(h)}
}
const liveClosed=j=>j&&['completed','cancelled'].includes(j.status);
function sameSession(){return liveSession?.id&&liveSession?.token}
async function pollLive(force=false){
 if(!sameSession()||liveBusy||document.hidden||view!=='connected')return;
 const old=liveJob,session=liveSession;
 liveBusy=true;
 try{const j=normalizeJob(await liveFetch('/api/job/'+session.id,session));if(liveSession!==session)return;liveJob=j;liveLastSync=Date.now();liveError='';if(session.pending){const {pending,...rest}=session;setLiveSession(rest)}if(liveClosed(j)&&liveSharing)await stopLiveLocation(false);
 const editing=document.activeElement?.closest?.('#live-quote,#live-pin,#live-create,#live-join');
 if(force||!old||j.revision!==old.revision||j.status!==old.status||JSON.stringify(j.driverLocation)!==JSON.stringify(old.driverLocation)||JSON.stringify(j.mechanicLocation)!==JSON.stringify(old.mechanicLocation)){if(!editing||force||!old||old.status!==j.status)liveRender()}else if(!editing)liveRender()
 }catch(e){if(e.status===401||e.status===404||e.status===410){liveError=t('This paired job is unavailable or expired. Start a new test if needed.','यह जुड़ा काम नहीं मिला या खत्म हो गया। नया टेस्ट शुरू करें।')}else liveError=t('Connection interrupted. Retrying on the next update.','कनेक्शन में दिक्कत। अगले अपडेट में कोशिश होगी।');if(!document.activeElement?.closest?.('form'))liveRender()}
 finally{liveBusy=false}
}
function startLive(){if(liveEntered)return;liveEntered=true;livePoll=setInterval(()=>pollLive(),5000);if(sameSession())queueMicrotask(()=>pollLive(true))}
async function stopLiveLocation(send=true){
 if(watchId!==null&&navigator.geolocation)navigator.geolocation.clearWatch(watchId);watchId=null;const was=liveSharing;liveSharing=false;
 if(send&&was&&sameSession()&&!liveClosed(liveJob)){try{const j=normalizeJob(await liveFetch('/api/job/'+liveSession.id+'/action',liveSession,'POST',{action:'stop-share',revision:liveJob?.revision??0}));liveJob=j;liveLastSync=Date.now()}catch{liveError=t('Location stopped on your phone; the server may show the last point briefly.','फोन पर लोकेशन बंद है; आखिरी पिन कुछ देर दिख सकता है।')}}
}
function connectedLeave(){liveEntered=false;if(livePoll)clearInterval(livePoll);livePoll=null;liveMapOpen=false;void stopLiveLocation(true)}
window.addEventListener('pagehide',()=>{void stopLiveLocation(true)});
document.addEventListener('visibilitychange',()=>{if(document.hidden){liveMapOpen=false;void stopLiveLocation(true)}else if(view==='connected'){liveRender();void pollLive(true)}});
async function liveMutate(action,extra={}){
 if(!sameSession()||!liveJob||liveBusy)return;
 liveBusy=true;liveError='';
 try{liveJob=normalizeJob(await liveFetch('/api/job/'+liveSession.id+'/action',liveSession,'POST',{action,revision:liveJob.revision,...extra}));liveLastSync=Date.now();if(liveClosed(liveJob))await stopLiveLocation(false)}
 catch(e){liveError=e.message;if(e.status===409){liveBusy=false;await pollLive(true);liveError=e.message}}
 finally{liveBusy=false;liveRender()}
}
function shareCode(role){const invite=role==='mechanic'?liveSession.mechanicInvite:liveSession.ownerInvite;return 'RATHIK:'+liveSession.id+':'+invite}
function shareText(value){if(window.RathikNative?.shareText){window.RathikNative.shareText(value);return}if(navigator.share){navigator.share({text:value}).catch(()=>{}) ;return}navigator.clipboard?.writeText(value).then(()=>toast(t('Code copied','कोड कॉपी हुआ'))).catch(()=>toast(t('Select and copy the code.','कोड चुनकर कॉपी करें।')))}
function startLocation(){
 if(liveRole==='owner'||!sameSession()||!liveJob||liveClosed(liveJob)||liveSharing)return;
 if(!navigator.geolocation){liveError=t('GPS unavailable.','GPS उपलब्ध नहीं।');liveRender();return}
 if(!confirm(t('Share your live foreground GPS with the paired job participant? Your coordinate will be sent to the test server while this screen is open. You can stop at any time.','इस जुड़े काम में अपना लाइव GPS साझा करें? यह स्क्रीन खुली रहने पर लोकेशन टेस्ट सर्वर पर जाएगी। आप कभी भी रोक सकते हैं।')))return;
 liveSharing=true;lastSent=0;liveRender();
 watchId=navigator.geolocation.watchPosition(async p=>{
 if(!liveSharing||document.hidden||Date.now()-lastSent<7000||!sameSession()||!liveJob)return;lastSent=Date.now();
 const location={lat:p.coords.latitude,lon:p.coords.longitude,accuracy:Math.max(0,p.coords.accuracy||0)};
 try{const j=normalizeJob(await liveFetch('/api/job/'+liveSession.id+'/action',liveSession,'POST',{action:'location',revision:liveJob.revision,consent:true,location}));liveJob=j;liveLastSync=Date.now();if(liveClosed(j))await stopLiveLocation(false);if(!document.activeElement?.closest?.('form'))liveRender()}
 catch(e){liveError=t('Location update failed; trying again.','लोकेशन अपडेट नहीं हुआ, फिर कोशिश होगी।');if(!document.activeElement?.closest?.('form'))liveRender()}
 },()=>{void stopLiveLocation(true);liveError=t('Location permission denied or GPS unavailable.','लोकेशन की अनुमति नहीं या GPS उपलब्ध नहीं।');liveRender()},{enableHighAccuracy:true,maximumAge:0,timeout:12000})
}
function liveFresh(p){return p&&Number.isFinite(p.lat)&&Number.isFinite(p.lon)&&Number.isFinite(p.at)&&Date.now()-p.at<45000}
function distanceKm(a,b){const r=Math.PI/180,dl=(b.lat-a.lat)*r,do_=(b.lon-a.lon)*r;const z=Math.sin(dl/2)**2+Math.cos(a.lat*r)*Math.cos(b.lat*r)*Math.sin(do_/2)**2;return 6371*2*Math.asin(Math.min(1,Math.sqrt(z)))}
function projected(lat,lon,z){const n=2**z,phi=Math.max(-85,Math.min(85,lat))*Math.PI/180;return {x:(lon+180)/360*n*256,y:(1-Math.asinh(Math.tan(phi))/Math.PI)/2*n*256}}
function liveMapHtml(j){if(liveRole==='owner')return '';
 const d=liveFresh(j.driverLocation)?j.driverLocation:null,m=liveFresh(j.mechanicLocation)?j.mechanicLocation:null;
 const freshness=p=>p?t('Updated '+Math.max(0,Math.round((Date.now()-p.at)/1000))+'s ago','अपडेट '+Math.max(0,Math.round((Date.now()-p.at)/1000))+' सेकंड पहले'):t('Not sharing / stale','शेयर नहीं / पुरानी');
 let out='<section class="card"><div class="map-title"><h2>'+t('Live location','लाइव लोकेशन')+'</h2><span class="profile-badge">'+t('Paired test','जोड़ा टेस्ट')+'</span></div><div class="live-locations"><span><i class="live-dot driver"></i><strong>'+t('Driver','ड्राइवर')+'</strong><small>'+freshness(d)+'</small></span><span><i class="live-dot mechanic"></i><strong>'+t('Mechanic','मैकेनिक')+'</strong><small>'+freshness(m)+'</small></span></div>'+(d&&m?'<p class="hint">'+t('Straight-line distance: ','सीधी दूरी: ')+distanceKm(d,m).toFixed(1)+' km</p>':'');
 if((d||m)&&liveMapOpen){
   const points=[d&&{...d,role:'driver'},m&&{...m,role:'mechanic'}].filter(Boolean);
   const mid=points.reduce((s,p)=>({lat:s.lat+p.lat/points.length,lon:s.lon+p.lon/points.length}),{lat:0,lon:0});
   let z=15;if(d&&m)while(z>3&&Math.hypot(projected(d.lat,d.lon,z).x-projected(m.lat,m.lon,z).x,projected(d.lat,d.lon,z).y-projected(m.lat,m.lon,z).y)>170)z--;
   const c=projected(mid.lat,mid.lon,z),cx=Math.floor(c.x/256),cy=Math.floor(c.y/256),n=2**z;
   let tiles='';for(let dy=-1;dy<=1;dy++)for(let dx=-1;dx<=1;dx++){const x=cx+dx,y=cy+dy;if(y<0||y>=n)continue;tiles+='<img src="https://tile.openstreetmap.org/'+z+'/'+((x+n)%n)+'/'+y+'.png" alt="" style="left:calc(50% + '+(x*256-c.x).toFixed(2)+'px);top:calc(50% + '+(y*256-c.y).toFixed(2)+'px)">'}
   out+='<div class="raster-map live-map" aria-label="'+t('Paired live map','लाइव नक्शा')+'">'+tiles+points.map(p=>{const x=projected(p.lat,p.lon,z);return '<span class="live-pin '+p.role+'" style="left:calc(50% + '+(x.x-c.x).toFixed(1)+'px);top:calc(50% + '+(x.y-c.y).toFixed(1)+'px)">'+ic(p.role==='driver'?'truck':'wrench')+'</span>'}).join('')+'<small class="map-credit">© OpenStreetMap contributors</small></div>'+liveBtn('Hide map','नक्शा छुपाएँ','map','location','secondary wide');
 }else if(d||m)out+=liveBtn('Show map','नक्शा दिखाएँ','map','location','secondary wide');
 if(!liveClosed(j))out+=liveSharing?liveBtn('Stop sharing','लोकेशन शेयर बंद','gps-stop','close','danger wide'):liveBtn('Share my GPS','मेरी GPS लोकेशन शेयर','gps-start','location');
 return out+'<p class="hint">'+t('Foreground only. Map tiles are requested from OpenStreetMap; points expire after 45 seconds without updates. No road ETA or turn-by-turn routing.','सिर्फ ऐप खुला होने पर। नक्शा OpenStreetMap से आता है; 45 सेकंड बाद पुरानी लोकेशन हटती है। सड़क का समय या नेविगेशन नहीं।')+'</p></section>'
}
function liveCreateScreen(){return title('Connected test','लाइव कनेक्टेड टेस्ट',t('Send a real test request to a paired mechanic phone.','जोड़े गए मैकेनिक के फोन पर टेस्ट रिक्वेस्ट भेजें।'))+card('<form id="live-create"><label>'+t('Vehicle','गाड़ी')+'</label><select class="field" name="vehicle">'+classes.map(c=>'<option value="'+c.id+'" '+(liveInput.vehicle===c.id?'selected':'')+'>'+esc(vlabel(c.id))+'</option>').join('')+'</select><label>'+t('Problem','खराबी')+'</label><select class="field" name="issue">'+issues.map(i=>'<option value="'+i.id+'" '+(liveInput.issue===i.id?'selected':'')+'>'+esc(label(i.id))+'</option>').join('')+'</select>'+input('landmark','Nearby place / road','पास की जगह / सड़क',liveInput.landmark,'text','required maxlength="120"')+input('direction','Direction (optional)','दिशा (वैकल्पिक)',liveInput.direction,'text','maxlength="80"')+input('details','Details (optional)','जानकारी (वैकल्पिक)',liveInput.details,'text','maxlength="160"')+'<label class="choice-item"><input type="checkbox" name="ownerRequired" '+(liveInput.ownerRequired?'checked':'')+'><span>'+t('Fleet owner must approve price','गाड़ी मालिक से पैसे मंजूर करवाएँ')+'</span></label><label class="choice-item"><input type="checkbox" name="safe" required '+(liveInput.safe?'checked':'')+'><span>'+t('I am safe and understand this is a paired test, not actual roadside help.','मैं सुरक्षित हूँ और यह केवल जुड़ा टेस्ट है, असली मदद नहीं।')+'</span></label><button type="submit" class="button primary wide">'+ic('wrench')+t('Create connected request','लाइव टेस्ट रिक्वेस्ट बनाएं')+'</button></form>')}
function liveJoinScreen(){return title('Connect to a request','रिक्वेस्ट से जुड़ें',t('Ask the driver to share their one-time pairing code.','ड्राइवर से एक बार का पेयरिंग कोड लें।'))+card('<form id="live-join"><label>'+t('Pair code','पेयरिंग कोड')+'</label><textarea name="code" class="field" required rows="3" maxlength="140" placeholder="RATHIK:…">'+esc(liveInput.code)+'</textarea>'+(liveRole==='mechanic'?input('name','Mechanic name (optional)','मैकेनिक नाम (वैकल्पिक)',account().workshop||account().name,'text','maxlength="80"'):'')+'<p class="hint">'+t('A code is required; there is no public mechanic dispatch network yet.','कोड जरूरी है; अभी असली मैकेनिक नेटवर्क नहीं है।')+'</p><button type="submit" class="button primary wide">'+ic('check')+t('Join request','रिक्वेस्ट से जुड़ें')+'</button></form>')}
function liveJobScreen(j){
 const en=t('Connected request','कनेक्टेड रिक्वेस्ट'),isClosed=liveClosed(j);
 let html=title(en,en,t('Test job connected across devices.','अलग फोन पर टेस्ट काम जुड़ा है।'))+'<div class="card"><div class="history-meta"><span class="status-pill">'+esc(statusLabel(j.status))+'</span><small>'+t('Paired test','जोड़ा टेस्ट')+' • '+esc(j.id.slice(-6))+'</small></div><h2>'+esc(vlabel(j.vehicle))+' · '+esc(label(j.issue))+'</h2><p>'+ic('location')+' '+esc(j.landmark)+(j.direction?' · '+esc(j.direction):'')+'</p>'+(j.details?'<p>'+esc(j.details)+'</p>':'')+(j.mechanicName?'<p>'+t('Mechanic: ','मैकेनिक: ')+esc(j.mechanicName)+'</p>':'')+'<p class="hint">'+t('Last server sync: ','आखिरी सर्वर अपडेट: ')+(liveLastSync?new Date(liveLastSync).toLocaleTimeString():'—')+'</p>';
 if(j.quote)html+='<div class="quote"><p>'+t('Estimate','खर्च का अनुमान')+'</p><strong>'+money(j.quote.total??(j.quote.visit+j.quote.labour+j.quote.parts))+'</strong><div class="quote-breakdown"><span>'+t('Visit','आना')+' '+money(j.quote.visit)+'</span><span>'+t('Labour','मजदूरी')+' '+money(j.quote.labour)+'</span><span>'+t('Parts','पार्ट्स')+' '+money(j.quote.parts)+'</span></div></div>';
 if(liveRole==='driver'&&!isClosed){
 if(!j.hasMechanic&&liveSession?.mechanicInvite)html+='<div class="pair-code"><label>'+t('Mechanic pairing code','मैकेनिक पेयरिंग कोड')+'</label><textarea class="field" rows="2" readonly>'+esc(shareCode('mechanic'))+'</textarea>'+liveBtn('Share mechanic code','मैकेनिक कोड शेयर करें','share-mechanic','phone','secondary wide')+'</div>';
 if(j.ownerRequired&&!j.hasOwner&&liveSession?.ownerInvite)html+='<div class="pair-code"><label>'+t('Fleet owner pairing code','गाड़ी मालिक पेयरिंग कोड')+'</label><textarea class="field" rows="2" readonly>'+esc(shareCode('owner'))+'</textarea>'+liveBtn('Share owner code','मालिक कोड शेयर करें','share-owner','phone','secondary wide')+'</div>';
 if(j.status==='quote')html+=j.ownerRequired?'<p class="hint">'+t('Waiting for fleet-owner approval.','मालिक की मंजूरी का इंतज़ार।')+'</p>':liveBtn('Approve estimate','पैसे मंजूर करें','approve');
 if(j.status==='arrived'&&j.completionPin)html+='<div class="pin-display"><small>'+t('Repair completion PIN — share only when work is done','काम पूरा होने पर ही PIN दें')+'</small><strong>'+esc(j.completionPin)+'</strong></div>';
 }
 if(liveRole==='owner'&&j.status==='quote')html+=liveBtn('Approve estimate','पैसे मंजूर करें','approve');
 if(liveRole==='mechanic'&&!isClosed){
 if(j.status==='requested')html+='<form id="live-accept">'+' '+'<button type="submit" class="button primary wide">'+ic('check')+t('Accept test job','टेस्ट काम स्वीकार करें')+'</button></form>';
 if(['accepted','quote','approved'].includes(j.status))html+='<form id="live-quote"><h3>'+t('Send / update estimate','खर्च भेजें / बदलें')+'</h3>'+input('visit','Visit charge (₹)','आने का शुल्क (₹)',j.quote?.visit??account().callout,'number','required min="0" max="100000"')+input('labour','Labour (₹)','मजदूरी (₹)',j.quote?.labour??account().labour,'number','required min="0" max="100000"')+input('parts','Parts (₹)','पार्ट्स (₹)',j.quote?.parts??0,'number','required min="0" max="100000"')+'<button type="submit" class="button primary wide">'+ic('check')+t('Send estimate','खर्च भेजें')+'</button></form>';
 if(j.status==='approved')html+=liveBtn('Start journey','सफर शुरू करें','enroute','truck');
 if(j.status==='enroute')html+=liveBtn('I have arrived','पहुँच गया','arrive','location');
 if(j.status==='arrived')html+='<form id="live-pin">'+input('pin','Driver completion PIN','ड्राइवर का काम पूरा PIN','','text','inputmode="numeric" required pattern="[0-9]{4}" maxlength="4"')+'<button type="submit" class="button primary wide">'+ic('check')+t('Complete repair','काम पूरा करें')+'</button></form>'
 }
 if(!isClosed&&liveRole!=='mechanic')html+=liveBtn('Cancel test job','टेस्ट काम रद्द करें','cancel','close','danger wide');
 html+=liveBtn('Refresh status','स्टेटस अपडेट','refresh','clock','secondary wide')+(isClosed?liveBtn('Start another test','नया टेस्ट शुरू करें','forget','plus','secondary wide'):'')+'</div>'+liveMapHtml(j);
 return html
}
function connectedPanel(){startLive();let html='<div class="live-beta-note">'+ic('wifi')+'<span>'+t('Private pair code · real server updates · not a public emergency service','निजी पेयर कोड · असली सर्वर अपडेट · आपातकालीन सेवा नहीं')+'</span></div>';if(liveError)html+='<div role="alert" class="card safety-card">'+esc(liveError)+'</div>';if(sameSession()&&!liveJob)html+=card('<h2>'+t('Connecting…','कनेक्ट हो रहा है…')+'</h2>'+liveBtn('Retry','फिर कोशिश करें','refresh','clock','secondary wide')+liveBtn('Forget unavailable test','टेस्ट हटाएँ','forget','close','secondary wide'));else html+=liveJob?liveJobScreen(liveJob):liveRole==='driver'?liveCreateScreen():liveJoinScreen();return html}
root.addEventListener('submit',async e=>{
 const id=e.target.id;if(!id.startsWith('live-'))return;e.preventDefault();const f=new FormData(e.target);
 if(id==='live-create'&&!sameSession()&&!liveBusy){
 liveInput={vehicle:String(f.get('vehicle')),issue:String(f.get('issue')),landmark:readField(f,'landmark',120),direction:readField(f,'direction',80),details:readField(f,'details',160),safe:f.has('safe'),ownerRequired:f.has('ownerRequired')};
 if(!liveInput.safe||!liveInput.landmark)return;
 const session={id:secureHex(12),token:secureHex(24),mechanicInvite:secureHex(24),ownerInvite:secureHex(24)};
 const body={id:session.id,mechanicInvite:session.mechanicInvite,ownerInvite:session.ownerInvite,...liveInput,shareLocation:false};setLiveSession({...session,pending:{path:'/api/create',body}});liveBusy=true;liveError='';try{liveJob=normalizeJob(await liveFetch('/api/create',session,'POST',body));setLiveSession(session);liveLastSync=Date.now()}catch(err){liveError=err.message}finally{liveBusy=false;liveRender()};return
 }
 if(id==='live-join'&&!sameSession()&&!liveBusy){
 liveInput.code=readField(f,'code',140);const m=liveInput.code.match(/^RATHIK:([a-fA-F0-9]{24}):([a-fA-F0-9]{32,64})$/);if(!m){liveError=t('Please enter the exact pairing code.','सही पेयरिंग कोड डालें।');liveRender();return}
 const session={id:m[1].toLowerCase(),token:secureHex(24)},path='/api/job/'+session.id+'/join',body={role:liveRole,invite:m[2].toLowerCase(),...(liveRole==='mechanic'?{name:readField(f,'name',80)}:{})};setLiveSession({...session,pending:{path,body}});liveBusy=true;try{liveJob=normalizeJob(await liveFetch(path,session,'POST',body));setLiveSession(session);liveLastSync=Date.now();liveError=''}catch(err){liveError=err.message}finally{liveBusy=false;liveRender()}return
 }
 if(id==='live-accept'){await liveMutate('accept');return}
 if(id==='live-quote'){const quote={visit:Number(f.get('visit')),labour:Number(f.get('labour')),parts:Number(f.get('parts'))};if(Object.values(quote).some(v=>!Number.isInteger(v)||v<0||v>100000))return;await liveMutate('quote',quote);return}
 if(id==='live-pin'){await liveMutate('complete',{pin:readField(f,'pin',4)});return}
});
root.addEventListener('click',async e=>{const b=e.target.closest('[data-action]'),a=b?.dataset.action;if(!a?.startsWith('live:'))return;const act=a.slice(5);
 if(act==='refresh'){if(liveSession?.pending&&!liveBusy){const session=liveSession, {path,body}=session.pending;liveBusy=true;try{liveJob=normalizeJob(await liveFetch(path,session,'POST',body));const {pending,...rest}=session;setLiveSession(rest);liveLastSync=Date.now();liveError=''}catch(err){liveError=err.message}finally{liveBusy=false;liveRender()}}else await pollLive(true);return}
 if(act==='gps-start'){startLocation();return}if(act==='gps-stop'){await stopLiveLocation(true);liveRender();return}
 if(act==='map'){if(!liveMapOpen&&!confirm(t('Show map? Approximate map tiles are requested from OpenStreetMap.','नक्शा दिखाएँ? OpenStreetMap से नक्शे की टाइल मंगाई जाएँगी।')))return;liveMapOpen=!liveMapOpen;liveRender();return}
 if(act==='share-mechanic'||act==='share-owner'){shareText(shareCode(act==='share-mechanic'?'mechanic':'owner'));return}
 if(act==='forget'){if(!liveClosed(liveJob)&&!confirm(t('Forget this local paired test? This may prevent rejoining.','इस फोन से जुड़ा टेस्ट हटाएँ? दोबारा जुड़ना संभव नहीं हो सकता।')))return;await stopLiveLocation(true);setLiveSession(null);liveJob=null;liveError='';liveRender();return}
 if(act==='cancel'&&!confirm(t('Cancel this paired test?','जुड़ा टेस्ट रद्द करें?')))return;
 if(['approve','enroute','arrive','cancel'].includes(act))await liveMutate(act);
});
if(view==='home')render();
