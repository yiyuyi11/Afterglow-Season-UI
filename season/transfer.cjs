// Compile the supplied browser DOM to AUI layout boxes. No screenshot or raster export.
const {chromium}=require('playwright-core');
const fs=require('fs'),url=require('url'),path=require('path');
const out=process.argv[3], source=path.resolve(process.argv[2]);
fs.mkdirSync(out,{recursive:true});
(async()=>{
const browser=await chromium.launch({executablePath:process.env.CHROME||'C:/Program Files/Google/Chrome/Application/chrome.exe',headless:true});
try{
const page=await browser.newPage({viewport:{width:1280,height:720}});
page.on('pageerror',e=>console.error(e.message));
await page.goto(url.pathToFileURL(source).href);
await page.waitForTimeout(450);
if(!await page.evaluate(()=>getComputedStyle(document.body).display==='flex'))throw Error("Tailwind missing");
const exported=await page.evaluate(async()=>{
 const base=JSON.stringify(S), layouts={}, counts={}, css=document.querySelector('style:not([type])')?.textContent;
 const sheet=[...document.querySelectorAll("style")].find(s=>s.textContent.includes('@keyframes efIn')).textContent;
 const keyframes=Array.from([...document.styleSheets].flatMap(s=>Array.from(s.cssRules))).filter(r=>r.type===7).map(r=>r.cssText).join('\n');
 const px=v=>v.replace(/(-?[\d.]+)px/g,(_,n)=>Number(n)*2+'px');
 const esc=t=>t.replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;');
 const pos=(v,d)=>+(100*v/Math.max(1,d)).toFixed(5)+'%';
 const rect=(b,p)=>'position:absolute;left:'+pos(b.x-p.x,p.width)+';top:'+pos(b.y-p.y,p.height)+';width:'+pos(b.width,p.width)+';height:'+pos(b.height,p.height)+';';
 let actions=[], motion=new Map(), transforms=new Map();
 function convert(e,parent){
   const s=getComputedStyle(e),b=e.getBoundingClientRect();
   if(s.display==='none'||s.visibility==='hidden'||!b.width||!b.height)return '';
   let style=rect(b,parent),attr='',content='';
   if(s.opacity!=='1')style+='opacity:'+s.opacity+';';
   if(s.zIndex!=='auto')style+='z-index:'+s.zIndex+';';
   if(motion.has(e))style+='animation:'+motion.get(e)+';';
   if(transforms.has(e))style+='transform:'+transforms.get(e)+';';
   if(e instanceof SVGElement){
     const svg=e.cloneNode(true);
     svg.removeAttribute('class');svg.removeAttribute('width');svg.removeAttribute('height');
     // AUI allocates each canvas at 4x per axis. Keep at least 2 physical samples per output pixel.
     const ratio=b.width*b.height>15000 ? 4 : 1;
     if(ratio>1){
       const small={x:b.x+b.width*.375,y:b.y+b.height*.375,width:b.width/4,height:b.height/4};
       style=style.replace(rect(b,parent),rect(small,parent))+'transform-origin:50% 50%;transform:scale(4);';
     }
     svg.setAttribute('style',style+'pointer-events:none;');
     return svg.outerHTML.replaceAll('currentColor',s.color);
   }
   if(s.backgroundColor!=='rgba(0, 0, 0, 0)')style+='background-color:'+s.backgroundColor+';';
   if(s.backgroundImage!=='none')style+='background:'+px(s.backgroundImage)+';';
   if(s.borderTopLeftRadius!=='0px'||s.borderBottomRightRadius!=='0px')style+='border-radius:'+px(s.borderRadius)+';';
   if(s.boxShadow!=='none')style+='box-shadow:'+px(s.boxShadow)+';';
   if(s.overflowX==='hidden')style+='overflow:hidden;';
   if(s.pointerEvents==='none')style+='pointer-events:none;';
   for(const edge of ['top','left','bottom','right']){
     const v=s.getPropertyValue('border-'+edge+'-width');
     if(parseFloat(v)>0)style+='border-'+edge+':'+px(v)+' solid '+s.getPropertyValue('border-'+edge+'-color')+';';
   }
   if(e.onclick||e.onchange||e.dataset.screen||e.tagName==='INPUT'){
     let key=Object.keys(e.dataset)[0]||e.id,value=e.dataset[key]||'';
     if(key){const i=actions.length;actions.push([key,value]);attr=' id="ref'+i+'"';style+='cursor:pointer;'}
   }
   if(e.tagName==='INPUT'&&e.type==='checkbox')style+='background-color:'+(e.checked?'#e9f93b':'#31343a')+';border:2px solid #8b9096;';
   for(const ch of e.childNodes){
     if(ch.nodeType===1){content+=convert(ch,b);continue;}
     if(ch.nodeType!==3||!ch.textContent.trim())continue;
     const range=new Range();range.selectNodeContents(ch);
     const t=range.getBoundingClientRect();
     if(!t.width)continue;
     const font='font-size:'+px(s.fontSize)+';line-height:'+px(s.lineHeight)+';color:'+s.color+';font-weight:'+(+s.fontWeight>=600?'bold':'normal')+';';
     const line=range.getClientRects().length===1;
     content+='<div style="'+rect({x:t.x,y:t.y,width:line?t.width+2:Math.max(t.width,b.right-t.left),height:t.height+2},b)+font+(line?'white-space:nowrap;':'')+'pointer-events:none;">'+esc(ch.textContent.trim().replace(/\s+/g,' '))+'</div>';
   }
   return '<div'+attr+' style="'+style+'">'+content+'</div>';
 }
 const stop=document.createElement('style');document.head.appendChild(stop);
 async function compile(id,state={},click){
   Object.assign(S,JSON.parse(base),state);render();
   if(click)document.querySelector(click)?.click();
   await new Promise(r=>setTimeout(r,24));
   stop.textContent='*{transition:none!important;animation-play-state:paused!important;}';
   actions=[];motion.clear();transforms.clear();
   const root=document.getElementById('stage');
   for(const e of document.body.querySelectorAll('*')){
     const s=getComputedStyle(e);
     if(s.animationName!=='none')motion.set(e,[s.animationName,s.animationDuration,s.animationTimingFunction,s.animationDelay,s.animationIterationCount,s.animationFillMode].join(' '));
     else if(s.transform.startsWith('matrix(')){
       const m=new DOMMatrix(s.transform);let a=Math.atan2(m.b,m.a)*180/Math.PI;
       if(Math.abs(a)>0.01)transforms.set(e,'rotate('+a+'deg)');
     }
   }
   stop.textContent='*{transition:none!important;animation:none!important;transform:none!important;}';
   const frame={x:0,y:0,width:1280,height:720};
   const doc=convert(document.body.firstElementChild,frame)+convert(root,frame);
   layouts[id]={doc,actions};
   counts[id]=[root.querySelectorAll('svg').length,(doc.match(/<svg/g)||[]).length,motion.size,actions.length,root.clientHeight];
   stop.textContent='';
 }
 for(const screen of ['hud','quest','activity','radar','shop','gacha','tech','chunk'])await compile(screen,{screen});
 for(const server of ['aero','tech'])for(const t of TECH_GUIDES[server])for(let j=0;j<t.steps.length;j++)
   await compile(t.id+'-'+j,{screen:'tech',techSrv:server,techSel:t.id,ponderStep:j});
 for(const a of ACT_TABS)await compile(a.id,{screen:'activity',actTab:a.id});
 for(const q of QUESTS)await compile(q.id,{screen:'quest',qSel:q.id});
 for(const k of ['主线','赛季','副本','事件'])await compile('cat'+k,{screen:'quest',qCat:k});
 for(const ch of ['航空学','生电','小队','系统'])await compile('chat'+ch,{screen:'hud',chatCh:ch});
 await compile('closed',{screen:'hud',chatOpen:false});
 await compile('dungeon',{screen:'radar',radarFocus:'dungeon'});
 for(const pool of GACHA_POOLS){
   await compile(pool.id,{screen:'gacha',gachaPool:pool.id});
   for(const n of [1,10])await compile(pool.id+'x'+n,{screen:'gacha',gachaPool:pool.id},'[data-pull="'+n+'"]');
 }
 for(const tab of ['赛季兑换所','源石交易所','讨伐军需库','副本词缀所','信用交易所'])await compile('tab'+tab,{screen:'shop',shopTab:tab});
 for(const item of SHOP_SHELVES)await compile('shelf'+item.id,{screen:'shop',shopShelf:item.id});
 const fx={};
 for(const screen of ['hud','quest','activity','radar','shop','gacha','tech','chunk']){
   playTransition(screen);
   fx[screen]=screen==='gacha'||screen==='activity'?Array.from(tileHost.children,(e,i)=>'<div class="ef-tile run'+(e.classList.contains('hatch')?' waveHatch':'')+'" style="position:absolute;left:'+(i%8)*12.5+'%;top:'+Math.floor(i/8)*20+'%;width:12.5%;height:20%;animation-delay:'+e.style.animationDelay+';"></div>').join(''):fxLayer.innerHTML;
 }
 return {layouts,fx,counts,styles:px(keyframes+'\n'+sheet.slice(sheet.indexOf('.ef-tile {'),sheet.indexOf('button:active')).replace(/@keyframes[^}]+(?:\}[^}]+)*?\}\s*\}/g,''))};
});
fs.writeFileSync(path.join(out,'original.json'),JSON.stringify({layouts:exported.layouts,fx:exported.fx}));
fs.writeFileSync(path.join(out,'motion.css'),exported.styles);
console.log(Object.entries(exported.counts).slice(0,8));
for(const k of ['hud','radar','quest','chunk','activity','tech','gacha','shop'])console.log(k,exported.layouts[k].actions.slice(8,19))
}finally{await browser.close()}
})()
