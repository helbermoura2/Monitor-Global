// Private, opt-in Cell Broadcast SCREEN relay: Android phone -> paired Android TV.
// A phone-observed notification is never presented as an independently verified CAP source.
// Uses the EXISTING Durable Object class in a dedicated instance; no KV, paid service or extra binding.
const PREFIX='argos-phone-civil-v1:', PAIR_MS=10*60_000, DEVICE_MS=90*86400_000, EVENT_MS=5*60_000;
// Tombstone anti-replay: a notificacao do cell broadcast continua na cortina
// e a acessibilidade a rele a cada minuto; o mesmo conteudo substantivo nao
// pode gerar evento nem UUID novos por 24h (contadas da primeira aceitacao,
// sem renovar a cada releitura). Simulacao manual mantem a janela curta,
// senao o botao de teste ficaria bloqueado por um dia.
const TOMBSTONE_MS=24*3600_000, TEST_DEDUPE_MS=150_000, TOMBSTONE_MAX=128;
const CINEMA_ONLINE_MS=60_000, CINEMA_COMMAND_MS=75_000;
// Fase 2 Argos no Mosaico: escopo 'overlay' (tarjas da TV ligadas/desligadas
// pelo celular). Mesmo trilho do Cinema, com versao monotonica do estado.
const SCOPES={civil:{codeField:'currentCode',members:'phones'},
 cinema:{codeField:'cinemaCode',members:'cinemaPhones'},
 overlay:{codeField:'overlayCode',members:'overlayPhones'}};
const enc=new TextEncoder();
const reply=(value,status=200)=>new Response(JSON.stringify(value),{status,headers:{
 'content-type':'application/json; charset=utf-8','cache-control':'no-store, private',
 'pragma':'no-cache','x-content-type-options':'nosniff'}});
const secret=()=>Array.from(crypto.getRandomValues(new Uint8Array(32)),x=>x.toString(16).padStart(2,'0')).join('');
const code=()=>String(crypto.getRandomValues(new Uint32Array(1))[0]%100000000).padStart(8,'0');
const sha=async s=>Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256',enc.encode(s))),x=>x.toString(16).padStart(2,'0')).join('');
const key2=(type,id)=>PREFIX+type+':'+id;const key=key2;
const token=r=>{const raw=r.headers.get('authorization')||'';return /^Bearer [a-f0-9]{64}$/i.test(raw)?raw.slice(7).toLowerCase():'';};
async function readBody(req){
 if(Number(req.headers.get('content-length')||0)>1800)throw Error('invalid');
 const reader=req.body?.getReader();if(!reader)throw Error('invalid');
 let size=0;const pieces=[];
 try{
  for(;;){
   const {done,value}=await reader.read();if(done)break;
   size+=value.byteLength;if(size>1800)throw Error('invalid');
   pieces.push(value);
  }
 }finally{reader.releaseLock();}
 const bytes=new Uint8Array(size);let offset=0;
 for(const part of pieces){bytes.set(part,offset);offset+=part.byteLength;}
 const body=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(bytes));
 if(!body||Array.isArray(body)||typeof body!=='object')throw Error('invalid');
 return body;
}
async function budget(storage,request,category,limit,now){
 const ip=request.headers.get('cf-connecting-ip')||'unknown';
 const k=key('budget',await sha(category+':'+ip));
 const record=await storage.get(k),active=record&&record.until>now?record:{until:now+600_000,count:0};
 if(active.count>=limit)return false;
 await storage.put(k,{until:active.until,count:active.count+1});return true;
}
const allowedSource=p=>[
 'com.android.systemui','com.samsung.android.cellbroadcastreceiver','com.sec.android.cellbroadcastreceiver',
 'com.android.cellbroadcastreceiver','com.google.android.cellbroadcastreceiver'
].includes(p)||/^com\.(?:android|google)\.cellbroadcastreceiver\.[a-z0-9_.]+$/.test(p);
const normalize=s=>s.normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase().replace(/\s+/g,' ').trim();
// Remove UI-only differences between the same Cell Broadcast shown by Android
// notification and accessibility services. Never ignore locations, hazard
// words or warning instructions: different substantive text stays distinct.
// Volatile notification-shade chrome is NOT substantive: the accessibility
// reread of the same warning carries "Google · N minutos atras" (N grows
// every minute) plus action labels such as "Recolher", and that moving text
// used to change the hash and replay an EXTREMO on the TV every minute.
export function civilBroadcastFingerprintText(text,severity){
 let core=normalize(text).replace(/[^a-z0-9 ]+/g,' ').replace(/\s+/g,' ').trim();
 core=core
  // App label + relative time from the shade header, in every shape seen:
  // "google agora", "google agora mesmo", "google 8 minutos atras",
  // "google ha 8 min", "google 1 hora atras".
  .replace(/\bgoogle (?:agora(?: mesmo)?|(?:ha )?\d+ (?:segundos?|minutos?|min|horas?|dias?)(?: atras)?)\b/g,' ')
  // Same relative time without the app label (other skins/locales). The
  // trailing "atras" keeps substantive durations ("chuva ha 30 minutos",
  // "em 1 hora") inside the fingerprint.
  .replace(/\b\d+ (?:segundos?|minutos?|min|horas?|dias?) atras\b/g,' ')
  // Shade/dialog action labels read together with the warning body.
  .replace(/\b(?:recolher|expandir|ok)\b/g,' ')
  .replace(/\s+/g,' ').trim()
  // Leftover app label when the relative time arrived in a separate node.
  .replace(/^google /,'').replace(/ google$/,'').trim();
 const level=severity==='Extreme'?'extremo':'severo';
 // Different Android skins sometimes repeat the entire severity heading.
 const prefix=new RegExp('^(?:(?:alerta '+level+'|defesa civil) )+');
 core=core.replace(prefix,'').trim();
 return core;
}
// The device display name is volunteered by the paired app; it is not a hardware attestation.
// Only these short, fixed labels can be shown to the owner on the paired TV.
const deviceLabel=s=>s==='Galaxy S25 Ultra'||s==='Nothing Phone 1'?s:'Celular Android';
function validatedNotice(body,now){
 if(typeof body.text!=='string'||body.text.length<28||body.text.length>500||
    /[\x00-\x08\x0b\x0e-\x1f]/.test(body.text))return null;
 const text=body.text.replace(/\s+/g,' ').trim();
 const test=body.test===true;
 if(typeof body.observedAt!=='number'||body.observedAt<now-120_000||body.observedAt>now+15_000)return null;
 const level=body.severity,source=body.source,origin=body.packageName;
 if(!['Severe','Extreme'].includes(level))return null;
 if(test){
  if(source!=='MANUAL_TEST'&&source!=='ACESSIBILIDADE')return null;
  if(origin!=='top.monitorglobal.mobile.dev'||!normalize(text).includes('teste'))return null;
 }else{
  if(!['ACESSIBILIDADE','NOTIFICACAO'].includes(source)||!allowedSource(origin))return null;
  const n=normalize(text);
  // Real bodies do not always carry both phrases: the Android dialog
  // title supplies "Alerta severo/extremo" while the body may omit
  // "Defesa Civil" (and vice versa). Trusted package is provenance;
  // the declared level must still match a level word in the text.
  const levelPhrase=n.includes(level==='Severe'?'alerta severo':'alerta extremo');
  const civilLevel=n.includes('defesa civil')
    &&n.includes(level==='Severe'?'severo':'extremo');
  if((!levelPhrase&&!civilLevel)||
     n.includes('teste simulado')||n.includes('nao e um aviso real'))return null;
 }
 // No id yet: the UUID is minted only when the tombstone check accepts the
 // warning as new, so a replayed duplicate never creates a fresh identity.
 return {type:test?'test':'phone',severity:level,text,observedAt:body.observedAt,
   receivedAt:now,source:source,packageName:origin,expiresAt:now+(test?120000:EVENT_MS)};
}
async function activeTV(storage,request,now){
 const t=token(request);if(!t)return null;const id=await sha(t);const row=await storage.get(key('tv',id));
 return row&&row.expiresAt>now?{id,row}:null;
}
async function activePhone(storage,request,now,scope="civil"){
 const t=token(request);if(!t)return null;const id=await sha(t);const row=await storage.get(key('phone',id));
 if(!row||row.expiresAt<=now||(row.scope||'civil')!==scope)return null;
 const tv=await storage.get(key('tv',row.tvId));
 const members=tv?.[SCOPES[scope].members];
 return tv&&tv.expiresAt>now&&members?.includes(id)?{id,row,tv}:null;
}
async function issueCode(storage,tvId,previous,now,scope='civil'){
 if(previous)await storage.delete(key('pair',previous));
 for(let i=0;i<4;i++){
  const fresh=code();if(await storage.get(key('pair',fresh)))continue;
  await storage.put(key('pair',fresh),{tvId,expiresAt:now+PAIR_MS,scope});
  return fresh;
 }
 throw Error('pair_codes_busy');
}
function controlStatus(tv,now,key){
 const state=tv[key],online=!!state&&now-state.at<=CINEMA_ONLINE_MS;
 const command=state?.command;
 const status={online,allowed:state?.allowed===true,enabled:online?state.enabled:null,
  command:command?{id:command.id,state:command.state==='pending'&&command.expiresAt<=now?'expired':command.state}:null};
 if(key==='overlay'){status.version=state?.version||0;
  if(status.command)status.command.version=command.version||0;}
 return status;
}
async function controlSync(request,storage,now,key){
 const tv=await activeTV(storage,request,now);if(!tv)return reply({error:'not_paired'},401);
 const body=await readBody(request);
 if(typeof body.allowed!=='boolean'||typeof body.enabled!=='boolean'||
   (body.applied!==undefined&&(!/^[a-f0-9-]{36}$/.test(body.applied)||typeof body.applied!=='string'))||
   (body.appliedVersion!==undefined&&(!Number.isInteger(body.appliedVersion)||body.appliedVersion<0)))
  return reply({error:'invalid_state'},400);
 const result=await storage.transaction(async tx=>{
  const before=await tx.get(key2('tv',tv.id));if(!before||before.expiresAt<=now)return null;
  let command=before[key]?.command;
  if(command?.state==='pending'){
   if(!body.allowed)command={...command,state:'cancelled'};
   else if(body.applied===command.id&&
     (key!=='overlay'||body.appliedVersion===command.version))
    command={...command,state:body.enabled===command.enabled?'applied':'cancelled'};
   else if(command.expiresAt<=now)command={...command,state:'expired'};
  }
  const version=key==='overlay'?Math.max(before[key]?.version||0,command?.version||0):undefined;
  const next={allowed:body.allowed,enabled:body.enabled,at:now,command:command??null};
  if(key==='overlay')next.version=version;
  await tx.put(key2('tv',tv.id),{...before,[key]:next});
  const pending=command?.state==='pending'
   ?{id:command.id,enabled:command.enabled,expiresAt:command.expiresAt}:null;
  if(pending&&key==='overlay')pending.version=command.version;
  return {command:pending};
 });
 return result?reply(result):reply({error:'not_paired'},401);
}
async function controlPhone(request,storage,now,scope){
 const phone=await activePhone(storage,request,now,scope);if(!phone)return reply({error:'not_paired'},401);
 const members=SCOPES[scope].members;
 if(request.method==='GET'){
  const tv=await storage.get(key2('tv',phone.row.tvId));
  return tv?.[members]?.includes(phone.id)?reply(controlStatus(tv,now,scope)):reply({error:'not_paired'},401);
 }
 const body=await readBody(request);
 if(typeof body.enabled!=='boolean'||
   (body.baseVersion!==undefined&&(!Number.isInteger(body.baseVersion)||body.baseVersion<0)))
  return reply({error:'invalid_state'},400);
 if(!await budget(storage,request,scope+'-command',20,now))return reply({error:'rate_limited'},429);
 const result=await storage.transaction(async tx=>{
  const tv=await tx.get(key2('tv',phone.row.tvId));
  if(!tv||tv.expiresAt<=now||!tv[members]?.includes(phone.id))return {error:'not_paired',status:401};
  const state=controlStatus(tv,now,scope);
  if(!state.online||!state.allowed)return {error:'tv_unavailable',status:409};
  if(scope==='overlay'&&body.baseVersion!==undefined&&body.baseVersion!==state.version)
   return {error:'stale_version',status:409,version:state.version};
  const command={id:crypto.randomUUID(),enabled:body.enabled,state:'pending',expiresAt:now+CINEMA_COMMAND_MS};
  const next={...tv[scope],command};
  if(scope==='overlay'){command.version=(tv.overlay?.version||0)+1;next.version=command.version;}
  await tx.put(key2('tv',phone.row.tvId),{...tv,[scope]:next});
  const out={commandId:command.id};
  if(scope==='overlay')out.version=command.version;
  return out;
 });
 return reply(result,result.status||200);
}
export async function handleCivilPhoneRelay(request,storage,{now=Date.now()}={}){
 const path=new URL(request.url).pathname;
 const methods={
  '/civil-relay/v1/tv/register':'POST','/civil-relay/v1/tv/code':'POST','/civil-relay/v1/tv/poll':'GET',
  '/civil-relay/v1/tv/ack':'POST',
  '/civil-relay/v1/phone/pair':'POST','/civil-relay/v1/phone/send':'POST',
  '/civil-relay/v1/tv/cinema-code':'POST','/civil-relay/v1/tv/cinema':'POST','/civil-relay/v1/phone/cinema-pair':'POST',
  '/civil-relay/v1/tv/overlay-code':'POST','/civil-relay/v1/tv/overlay':'POST','/civil-relay/v1/phone/overlay-pair':'POST'
 };
 const cinemaControl=path==='/civil-relay/v1/phone/cinema';
 const overlayControl=path==='/civil-relay/v1/phone/overlay';
 if(!methods[path]&&!cinemaControl&&!overlayControl)return reply({error:'not_found'},404);
 if(cinemaControl||overlayControl?!['GET','POST'].includes(request.method):request.method!==methods[path])return reply({error:'method_not_allowed'},405);
 try{
  if(cinemaControl)return await controlPhone(request,storage,now,'cinema');
  if(overlayControl)return await controlPhone(request,storage,now,'overlay');
  if(path.endsWith('/tv/cinema'))return await controlSync(request,storage,now,'cinema');
  if(path.endsWith('/tv/overlay'))return await controlSync(request,storage,now,'overlay');
  if(path.endsWith('/tv/register')){
   if(!await budget(storage,request,'register',6,now))return reply({error:'rate_limited'},429);
   const tvToken=secret(),id=await sha(tvToken);
   const pairCode=await issueCode(storage,id,null,now);
   await storage.put(key('tv',id),{createdAt:now,expiresAt:now+DEVICE_MS,phones:[],currentCode:pairCode,events:[],recent:[]});
   return reply({tvToken,code:pairCode,codeExpiresAt:now+PAIR_MS});
  }
  if(path.endsWith('/tv/code')||path.endsWith('/tv/cinema-code')||path.endsWith('/tv/overlay-code')){
   const tv=await activeTV(storage,request,now);if(!tv)return reply({error:'not_paired'},401);
   if(!await budget(storage,request,'code',12,now))return reply({error:'rate_limited'},429);
   const scope=path.endsWith('/tv/cinema-code')?'cinema':path.endsWith('/tv/overlay-code')?'overlay':'civil';
   const field=SCOPES[scope].codeField;
   const pairCode=await storage.transaction(async tx=>{
    const current=await tx.get(key('tv',tv.id));
    const pin=await issueCode(tx,tv.id,current[field],now,scope);
    await tx.put(key('tv',tv.id),{...current,[field]:pin});
    return pin;
   });
   return reply({code:pairCode,codeExpiresAt:now+PAIR_MS});
  }
  if(path.endsWith('/phone/pair')||path.endsWith('/phone/cinema-pair')||path.endsWith('/phone/overlay-pair')){
   if(!await budget(storage,request,'pair',12,now))return reply({error:'rate_limited'},429);
   const data=await readBody(request),pin=String(data.code||'');
   if(!/^[0-9]{8}$/.test(pin))return reply({error:'invalid_code'},400);
   const scope=path.endsWith('/phone/cinema-pair')?'cinema':path.endsWith('/phone/overlay-pair')?'overlay':'civil';
   const field=SCOPES[scope].codeField,members=SCOPES[scope].members;
   const phoneToken=secret(),phoneId=await sha(phoneToken);
   const count=await storage.transaction(async tx=>{
    const pending=await tx.get(key('pair',pin));
    if(!pending||pending.expiresAt<=now||(pending.scope||'civil')!==scope)return 0;
    const tv=await tx.get(key('tv',pending.tvId));
    if(!tv||tv.expiresAt<=now||tv[field]!==pin)return 0;
    const phones=[...(tv[members]||[]).slice(-1),phoneId];
    await tx.delete(key('pair',pin));
    await tx.put(key('tv',pending.tvId),{...tv,[field]:'',[members]:phones});
    await tx.put(key('phone',phoneId),{tvId:pending.tvId,scope,expiresAt:now+DEVICE_MS,lastSend:0,count:0,windowAt:now});
    return phones.length;
   });
   return count?reply({phoneToken,paired:true,phones:count}):reply({error:'expired'},404);
  }
  if(path.endsWith('/phone/send')){
   const phone=await activePhone(storage,request,now);if(!phone)return reply({error:'not_paired'},401);
   const body=await readBody(request);
   const alert=validatedNotice(body,now);if(!alert)return reply({error:'invalid_notice'},400);
   const row=phone.row;
   const recent=now-row.windowAt<600000?row:{...row,windowAt:now,count:0};
   if(recent.count>=20)return reply({error:'rate_limited'},429);
   await storage.put(key('phone',phone.id),{...recent,count:recent.count+1,lastSend:now});
   // Clock-independent identifier for the SAME substantive warning, including
   // text coming from the notification vs accessibility UI. Do not use a
   // coarse time/geographic heuristic that could hide a second real warning.
   const fingerprint=await sha(alert.type+':'+alert.severity+':'
     +civilBroadcastFingerprintText(alert.text,alert.severity));
   const label=deviceLabel(body.deviceLabel);
   // Read the TV record INSIDE its transaction. Two phones can POST together;
   // stale copies of the TV state could otherwise each create a separate ID.
   const decision=await storage.transaction(async tx=>{
    const tv=await tx.get(key('tv',phone.row.tvId));
    if(!tv||tv.expiresAt<=now||!tv.phones?.includes(phone.id))
     return {error:'not_paired'};
    // Tombstones (tv.recent) outlive the 5-minute event: real warnings are
    // remembered for 24h, manual tests only for the old short window. The
    // fingerprint already encodes the type, so the incoming type picks the
    // window. Entries are pruned here, on the next send.
    const windowMs=alert.type==='test'?TEST_DEDUPE_MS:TOMBSTONE_MS;
    const previous=(tv.recent||[]).filter(x=>
     now-x.at<(x.type==='test'?TEST_DEDUPE_MS:TOMBSTONE_MS));
    const events=(tv.events||[]).filter(x=>x.expiresAt>now).slice(-9);
    const repeated=previous.find(x=>x.hash===fingerprint&&now-x.at<windowMs);
    if(repeated){
     const prior=events.find(x=>x.id===repeated.id);
     if(prior&&phone.id!==prior.firstPhone&&!prior.secondPhone){
      prior.secondPhone=phone.id;
      prior.secondDevice=label;
      prior.secondReceivedAt=now;
      prior.secondObservedAt=alert.observedAt;
      await tx.put(key('tv',phone.row.tvId),{...tv,events});
     }
     // Same id as the first acceptance, no new event, tombstone not renewed.
     return {accepted:true,duplicate:true,id:prior?.id||repeated.id||'',
      firstDevice:prior?.firstDevice||repeated.firstDevice||'Celular sem identificação',
      firstReceivedAt:prior?.firstReceivedAt||repeated.firstReceivedAt||0,
      consumed:!!repeated.ackedAt};
    }
    alert.id=crypto.randomUUID();
    alert.fingerprint=fingerprint; // lets the TV dedupe by content, not only UUID
    alert.firstPhone=phone.id; // internal; redacted from the TV poll
    alert.firstDevice=label;
    alert.firstReceivedAt=now; // Worker server clock, not phone detection clock
    alert.firstObservedAt=alert.observedAt;
    events.push(alert);
    await tx.put(key('tv',phone.row.tvId),
      {...tv,events,recent:[...previous.filter(x=>x.hash!==fingerprint),
       {hash:fingerprint,id:alert.id,at:now,type:alert.type,firstDevice:label,firstReceivedAt:now}]
       .slice(-TOMBSTONE_MAX)});
    return {accepted:true,duplicate:false,id:alert.id,firstDevice:label,
      firstReceivedAt:now,expiresAt:alert.expiresAt};
   });
   return decision.error==='not_paired'?reply({error:'not_paired'},401):reply(decision);
  }
  if(path.endsWith('/tv/ack')){
   // Optional consumption ack: a TV that already displayed the warning can
   // retire it from the poll queue immediately instead of waiting for the
   // 5-minute expiry. The tombstone stays, so a phone replay after the ack
   // is still a duplicate. Older TVs never call this and are unaffected.
   // The TV must ack only AFTER confirmed display: acking on receipt and
   // then crashing would retire a warning nobody saw.
   const tv=await activeTV(storage,request,now);if(!tv)return reply({error:'not_paired'},401);
   const body=await readBody(request);
   const ids=Array.isArray(body.ids)?body.ids:(typeof body.id==='string'?[body.id]:null);
   if(!ids||!ids.length||ids.length>20||
     ids.some(id=>typeof id!=='string'||!/^[a-f0-9-]{36}$/i.test(id)))
    return reply({error:'invalid_ack'},400);
   const wanted=new Set(ids.map(id=>id.toLowerCase()));
   const acked=await storage.transaction(async tx=>{
    const current=await tx.get(key('tv',tv.id));
    if(!current||current.expiresAt<=now)return null;
    const recognized=new Set();
    const events=(current.events||[]).filter(e=>{
     if(wanted.has(String(e.id||'').toLowerCase())){recognized.add(e.id);return false;}
     return e.expiresAt>now;
    });
    const recent=(current.recent||[]).map(x=>{
     if(!wanted.has(String(x.id||'').toLowerCase()))return x;
     recognized.add(x.id);
     return x.ackedAt?x:{...x,ackedAt:now};
    });
    if(recognized.size)await tx.put(key('tv',tv.id),{...current,events,recent});
    return [...recognized];
   });
   return acked?reply({acked,at:now}):reply({error:'not_paired'},401);
  }
  if(path.endsWith('/tv/poll')){
   const tv=await activeTV(storage,request,now);if(!tv)return reply({error:'not_paired'},401);
   const events=(tv.row.events||[]).filter(e=>e.expiresAt>now&&e.receivedAt<=now+15000)
    .slice(-10).map(({firstPhone,secondPhone,...visible})=>visible);
   return reply({events,pairedPhones:(tv.row.phones||[]).length,at:now});
  }
 }catch(e){
  if(e instanceof SyntaxError||e?.message==='invalid')return reply({error:'invalid_body'},400);
  return reply({error:'temporarily_unavailable'},503);
 }
 return reply({error:'not_found'},404);
}
