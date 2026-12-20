const {test}=require('node:test'),assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs');
function fixture(){
  let now=Date.parse('2026-12-20T20:00:00Z');
  const c={navigator:{onLine:true},Date:class extends Date{static now(){return now}}};
  vm.createContext(c);
  vm.runInContext(fs.readFileSync('js/data-freshness.js','utf8'),c);
  vm.runInContext(fs.readFileSync('js/selo-saude-fonte.js','utf8'),c);
  return {c,fresh:c.MonitorFreshness,selo:c.SeloSaudeFonte,advance:ms=>now+=ms,now:()=>now};
}
test('verde saudável, amarelo atrasada, vermelho sem resposta com idade desconhecida',()=>{
  const {fresh,selo,advance,now}=fixture();
  fresh.recordStatus('USGS','ok','',0,0,4600);
  assert.equal(selo.classify(fresh.snapshot('USGS',now()),now()).tone,'green');
  assert.equal(fresh.snapshot('USGS',now()).lastDurationMs,4600);
  advance(3*60000);
  const yellow=selo.classify(fresh.snapshot('USGS',now()),now());
  assert.equal(yellow.tone,'yellow');
  assert.match(yellow.age,/há 3 min/);
  fresh.recordStatus('EMSC','off','timeout');
  const red=selo.classify(fresh.snapshot('EMSC',now()),now());
  assert.equal(red.tone,'red');
  assert.equal(red.age,'desconhecido');
  assert.equal(red.ageCaption,'NÃO FINGIR FRESCOR');
  const waiting=selo.classify(fresh.snapshot('USP',now()),now());
  assert.equal(waiting.tone,'yellow');
  assert.equal(waiting.age,'desconhecido');
});
test('falha não renova última resposta boa nem inventa duração',()=>{
  const {fresh,selo,advance,now}=fixture();
  fresh.recordStatus('USP','ok','',0,0,850);
  const okAt=fresh.snapshot('USP',now()).lastOk;
  advance(60000);
  fresh.recordStatus('USP','off','sem resposta');
  const snap=fresh.snapshot('USP',now());
  assert.equal(snap.lastOk,okAt);
  assert.equal(snap.lastDurationMs,850);
  assert.equal(selo.durationText(snap.lastDurationMs),'850 ms');
  assert.equal(selo.durationText(null),'desconhecido');
  assert.equal(selo.durationText(4600),'4,6 segundos');
});
test('permalink do evento e próxima verificação',()=>{
  const {selo,now}=fixture();
  assert.equal(
    selo.permalink({id:'us 7000abc'},{origin:'https://monitorglobal.top',pathname:'/'}),
    'https://monitorglobal.top/?evento=us%207000abc'
  );
  assert.equal(selo.permalink({},null),'');
  assert.equal(selo.nextCheckText({lastAttempt:now(),interval:45000},now()),'em 45 s');
  assert.equal(selo.nextCheckText({},now()),'desconhecido');
  assert.deepEqual([...selo.SOURCES],['USGS','EMSC','USP']);
});
