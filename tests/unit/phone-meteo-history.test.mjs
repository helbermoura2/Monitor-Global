import test from 'node:test';import assert from 'node:assert/strict';
import {sanitizeRecord,prune,loadRecords,saveRecords,describe,KEY,RETENTION,MAX_RECORDS} from '../../android-mobile/app/src/main/assets/phone-meteo-history.mjs';
const now=Date.parse('2026-11-28T19:00:00Z'),radar={kind:'radar',product:'CAPPI',radar:'Pico do Couto',owner:'DECEA',time:now-600000,altitude:3000};
const store=()=>{const m=new Map();return {getItem:k=>m.get(k)??null,setItem:(k,v)=>m.set(k,v),removeItem:k=>m.delete(k)};};
test('strict local allowlist and deduplication',()=>{
 const r=sanitizeRecord({...radar,lat:-23.55,lon:-46.63,token:'secret',image:'data:image/png;base64,foo'},now);
 assert.deepEqual(r,{...radar,storedAt:now});assert.equal(prune([r,r],now).length,1);
 assert.equal(sanitizeRecord({...radar,time:now+1},now),null);assert.equal(sanitizeRecord({...radar,altitude:4500},now),null);
 assert.equal(sanitizeRecord({...radar,radar:'x\nx'},now),null);assert.match(describe(r).source,/INPE/);
});
test('satellite, forecast, motion timestamps and missing data',()=>{
 assert(sanitizeRecord({kind:'satellite',product:'ir',time:now-60000,coverage:1},now));
 assert.equal(sanitizeRecord({kind:'satellite',product:'unknown',time:now,coverage:1},now),null);
 assert.equal(sanitizeRecord({kind:'satellite',product:'ir',time:now,coverage:null},now),null);
 const f={kind:'forecast',product:'comparison',time:now,from:now+3600000,to:now+25*3600000,count:3};
 assert(sanitizeRecord(f,now));assert.equal(sanitizeRecord({...f,count:4},now),null);
 assert.equal(sanitizeRecord({...f,from:now-3600000},now),null);
 assert(sanitizeRecord({...radar,product:'Storm Tracker',previousTime:radar.time-600000,tracks:0},now));
 assert.equal(sanitizeRecord({...radar,product:'Storm Tracker',previousTime:radar.time+1,tracks:1},now),null);
});
test('retention, cap, corrupt storage, clear',()=>{
 const s=store(),r=sanitizeRecord(radar,now);
 assert.equal(saveRecords(s,[r,r],now).length,1);assert.equal(loadRecords(s,now).length,1);
 assert.equal(loadRecords(s,now+RETENTION).length,0);s.setItem(KEY,'bad json');assert.deepEqual(loadRecords(s,now),[]);
 const many=Array.from({length:200},(_,i)=>({...radar,time:now-60000-i*1000,storedAt:now}));assert.equal(saveRecords(s,many,now).length,MAX_RECORDS);
 s.removeItem(KEY);assert.deepEqual(loadRecords(s,now),[]);
});
