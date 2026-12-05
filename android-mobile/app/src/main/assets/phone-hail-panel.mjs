import {hailForecastUrl,normalizeHail} from './phone-hail-model.mjs';
const $=id=>document.getElementById(id),panel=$('hail-panel'),status=$('hail-status'),button=$('hail-query'),values=$('hail-values');
let point=null,controller=null,serial=0,last=0,expiry=0,fromSevere=false,cache=new Map();
const br=t=>new Date(t).toLocaleString('pt-BR',{timeZone:'America/Sao_Paulo',day:'2-digit',month:'2-digit',hour:'2-digit',minute:'2-digit'})+' BRT';
function close(){serial++;controller?.abort();controller=null;clearTimeout(expiry);panel.hidden=true;values.replaceChildren();button.disabled=false;point=null;fromSevere=false;}
function open(selected,severe=false){
 close();window.MonitorMap?.closeScientificPanels?.();window.dispatchEvent(new Event('argos-inpe-dismiss'));
 fromSevere=severe;point=selected??window.MonitorMap?.inpeCenter?.();panel.hidden=false;button.disabled=!point;
 $('hail-point').textContent=point?'Ponto selecionado: '+(point.name?point.name+' · ':'')+point.lat.toFixed(3)+', '+point.lon.toFixed(3):'Mapa indisponível.';
 status.textContent='Consulta manual das próximas 24 horas.';panel.scrollIntoView({block:'start'});
}
function render(data,at){const result=normalizeHail(data,point);values.replaceChildren();if(!result||!result.available){status.textContent='Previsão de granizo indisponível. Não é ausência de granizo.';return;}
 status.textContent=result.signals.length?result.signals.length+' horário(s) com sinal de granizo no modelo ICON · '+result.available+'/24 válidos.': 'Nenhum código de granizo nos '+result.available+'/24 horários válidos. Isso não exclui ocorrência.';
 for(const r of result.signals){const p=document.createElement('p');p.dataset.hail='true';p.textContent=br(r.time)+' · '+(r.code===96?'Tempestade com granizo leve':'Tempestade com granizo forte')+' (código '+r.code+', previsão do modelo)';values.append(p);}
 for(const r of result.rows.filter(row=>row.code===95)){
  const p=document.createElement('p');p.textContent=br(r.time)+' · Sinal de trovoada (código 95, previsão do modelo)';values.append(p);
 }
 const source=document.createElement('p');source.textContent='DWD ICON via Open-Meteo · consulta '+br(at)+' · sem observação confirmada';values.append(source);
 clearTimeout(expiry);expiry=setTimeout(()=>{if(!panel.hidden){values.replaceChildren();status.textContent='Consulta expirada. Consulte novamente.';}},Math.max(10,at+600000-Date.now()));
}
async function load(){if(!point||panel.hidden||controller)return;const key=point.lat.toFixed(3)+','+point.lon.toFixed(3),now=Date.now(),saved=cache.get(key);if(saved&&now-saved.at<600000){render(saved.data,saved.at);return;}
 if(now-last<15000){status.textContent='Aguarde antes de consultar novamente.';return;}
 const day=new Date(now).toISOString().slice(0,10);let count=0;try{const v=JSON.parse(localStorage.getItem('argos-hail-budget')||'null');if(v?.day===day&&Number.isSafeInteger(v.count)&&v.count>=0)count=v.count;}catch{}
 if(count>=12){status.textContent='Limite diário de consultas atingido.';return;}try{localStorage.setItem('argos-hail-budget',JSON.stringify({day,count:count+1}));}catch{}
 last=now;const c=new AbortController(),ticket=++serial;controller=c;button.disabled=true;status.textContent='Consultando modelo ICON…';values.replaceChildren();clearTimeout(expiry);const timer=setTimeout(()=>c.abort(),15000);
 try{const r=await fetch(hailForecastUrl(point),{signal:c.signal,credentials:'omit',redirect:'error'});if(!r.ok)throw Error('Fonte indisponível');if(Number(r.headers.get('content-length')||0)>32768||!r.body)throw Error('Resposta inválida');const reader=r.body.getReader();let size=0,text='',decoder=new TextDecoder();try{for(;;){const {done,value}=await reader.read();if(done)break;size+=value.length;if(size>32768){await reader.cancel();throw Error('Resposta extensa');}text+=decoder.decode(value,{stream:true});}text+=decoder.decode();}finally{reader.releaseLock();}
 const data=JSON.parse(text);if(ticket!==serial||panel.hidden)return;if(!normalizeHail(data,point))throw Error('Dados incompatíveis');cache.set(key,{data,at:now});while(cache.size>4)cache.delete(cache.keys().next().value);render(data,now);
 }catch{if(ticket===serial&&!panel.hidden)status.textContent='Previsão de granizo indisponível. Não é ausência de granizo.';}finally{clearTimeout(timer);if(controller===c){controller=null;button.disabled=false;}}
}
$('hail-toggle').addEventListener('click',()=>open());$('hail-close').addEventListener('click',()=>{const returnToSevere=fromSevere;close();if(returnToSevere)window.MonitorMap?.showSevereOverview?.();});button.addEventListener('click',load);window.addEventListener('argos-hail-pause',close);
$('national-monitor-local').addEventListener('click',()=>open(window.MonitorMap?.inpeCity?.()));
$('severe-hail-forecast').addEventListener('click',()=>open(window.MonitorMap?.inpeCity?.(),true));
