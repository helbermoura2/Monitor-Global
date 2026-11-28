const {test,expect}=require('@playwright/test');
test.use({serviceWorkers:'block',reducedMotion:'reduce'});
test('current share image keeps population in the panel but excludes verbose exposure from export',async({page})=>{
 const base=process.env.PUBLIC_SITE_URL||'http://127.0.0.1:4173';
 await page.route('**/*',r=>new URL(r.request().url()).origin===base?r.continue():r.abort());
 await page.goto(base+'/?verify=site-concept6-v1',{waitUntil:'domcontentloaded'});
 await page.waitForFunction(()=>window.__mgMapReady&&!__fetchGlobalFeedsEmAndamento);
 await page.evaluate(()=>{
  pausarBuscas();clearTimeout(cycleTimeout);window.__storyTexts=[];window.__storyImages=[];
  const fill=CanvasRenderingContext2D.prototype.fillText;
  CanvasRenderingContext2D.prototype.fillText=function(text,...args){
   if(this.canvas.width===1080)__storyTexts.push(String(text));
   return fill.call(this,text,...args);
  };
  const draw=CanvasRenderingContext2D.prototype.drawImage;
  CanvasRenderingContext2D.prototype.drawImage=function(...args){
   if(this.canvas.width===1080&&this.canvas.height===1920){
    const image=args[0];
    if(image instanceof HTMLImageElement&&image.complete&&image.naturalWidth>0){
     __storyImages.push({url:image.currentSrc||image.src,args:args.slice(1)});
    }
   }
   return draw.apply(this,args);
  };
 });
 const exposure={status:'available',method:'pager',provider:'USGS PAGER',ranges:[{population:123456},{population:12345},{population:1000}]};
 await page.route('**/population-exposure?**',r=>r.fulfill({json:exposure}));
 await page.route('https://server.arcgisonline.com/**',r=>r.fulfill({contentType:'image/png',body:Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=','base64')}));
 await page.evaluate(()=>{
  const q={id:'story-major',type:'earthquake',mag:8,depth:33,time:Date.now(),coords:[-80.75,7.54],place:'Panamá',source:'QA'};
  globalEvents=[q];showEventDetails(0,false);clearTimeout(cycleTimeout);
 });
 await expect(page.locator('#pd-grid-exposure')).toContainText('123');
 await page.evaluate(()=>{Object.defineProperty(navigator,'canShare',{value:()=>false,configurable:true});});
 const download=page.waitForEvent('download');await page.locator('#pd-share-btn').click();
 expect(await (await download).failure()).toBeNull();
 const texts=await page.evaluate(()=>__storyTexts.join(' '));
 // Integer and decimal magnitude labels convey the same supplied M8 event.
 expect(texts).toMatch(/(?:^|\s)M8(?:[,.]0)?(?=\s|$)/);
 // This fixture supplies no tsunami bulletin; do not demand an invented warning.
 expect(texts).not.toContain('AVISO DE TSUNAMI');
 // The active cartographic story uses engraved brand artwork, separate magnitude,
 // and coordinates instead of a tsunami row when no active bulletin exists.
 for(const needle of ['SISMO','Panamá','QA','33 km','PROFUNDIDADE','INTENSIDADE EST.','COORDENADAS','7,54° N','80,75° O','Anéis de localização; não indicam raio de dano.','argosorbis.com.br','Telegram · @argosorbis','Imagem de base: Esri, Maxar, Earthstar Geographics'])expect(texts).toContain(needle);
 expect(texts).not.toContain('TSUNAMI');
 expect(texts).not.toContain('Sem ameaça');
 const images=await page.evaluate(()=>__storyImages);
 // Check actual loaded assets drawn on the export, not just requested URLs or arbitrary drawImage calls.
 expect(images.some(({url,args})=>new URL(url).pathname.endsWith('/img/argos-share-engraving.webp')&&args.length===4&&args[0]===0&&args[1]===0&&args[2]===1080&&args[3]===1920)).toBe(true);
 expect(images.some(({url,args})=>new URL(url).pathname.includes('/World_Imagery/MapServer/export')&&args.length===4&&args[2]>1000&&args[3]>900)).toBe(true);
 for(const removed of ['123.456','VI+:','USGS PAGER','POPULAÇÃO POTENCIALMENTE EXPOSTA','COMO LER O MAPA · INTENSIDADE LOCAL','PESSOAS QUE PODEM TER SENTIDO','ALCANCE DA ONDA','CIDADES PRÓXIMAS','Animação do sismo','Replay do mapa'])expect(texts).not.toContain(removed);
 // The current renderer loads both packaged typefaces.
 expect(await page.evaluate(()=>[...document.fonts].some(f=>f.family==='StoryInter'&&f.status==='loaded'))).toBe(true);
 expect(await page.evaluate(()=>[...document.fonts].some(f=>f.family==='StorySerif'&&f.status==='loaded'))).toBe(true);
 // A genuine active tsunami bulletin must still replace the coordinate row.
 const tsunami=await page.evaluate(()=>SiteEventStory.profile({type:'earthquake',mag:8,depth:33,coords:[-80.75,7.54],imageTsunami:{state:'warning',stale:false}}).stats[2]);
 expect(tsunami).toEqual(['TSUNAMI','Aviso por região']);
});
