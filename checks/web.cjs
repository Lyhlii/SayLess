'use strict';
// Run with Node 22 + Playwright. No live model or user profile.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const {pathToFileURL}=require('node:url');
const pagePath=process.argv[2]||path.resolve(__dirname,'..','web','index.html');
const dest=process.argv[3]||path.resolve(__dirname,'..','build','previews');
const chrome=[process.env.CHROME_BIN,'C:/Program Files/Google/Chrome/Application/chrome.exe','C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe'].find(p=>p && fs.existsSync(p));
const asUrl=pathToFileURL(path.resolve(pagePath)).href;
fs.mkdirSync(dest,{recursive:true});
(async()=>{
 const browser=await chromium.launch({executablePath:chrome,headless:true,args:['--disable-background-networking']});
 try{
 for (const [width,height,mode,fresh] of [[390,844,'light',true],[390,844,'light',false],[320,640,'dark',false],[360,740,'dark',true],[412,853,'dark',false],[740,360,'light',false]]){
   const ctx=await browser.newContext({viewport:{width,height},isMobile:true,hasTouch:true,locale:'zh-CN'});
   await ctx.route(/^https?:/,r=>r.abort());
   const page=await ctx.newPage();
   page.setDefaultTimeout(4500);
   const errors=[];
   page.on('pageerror',e=>errors.push(String(e.message).slice(0,100)));
   await page.addInitScript(({fresh,mode})=>{
     const kv=new Map();
     kv.set('homebound.mode',mode);
     if (!fresh){
       kv.set('homebound.cfg',JSON.stringify({name:'SayLess',base:'https://test.invalid/v1',key:'local-placeholder',model:'test'}));
       kv.set('homebound.sessions',JSON.stringify([{id:'qa',title:'晚餐计划',createdAt:Date.now(),updatedAt:Date.now(),messages:[{role:'user',content:'晚餐计划'}]}]));
     }
     window.STORE={get:k=>kv.get(k)||'',set:(k,v)=>{kv.set(k,v);return 'OK'},del:k=>kv.delete(k),ok:()=>true};
     window.HB={version:()=>'0.4.0'};
     window.fetch=async()=>new Response('{"data":[{"id":"test"}]}',{status:200,headers:{'Content-Type':'application/json'}});
     window.testTaps=[];
     document.addEventListener('click',e=>{
       const a=e.target.closest('a.desk-entry');
       if(a){window.testTaps.push([a.href,e.isTrusted,e.defaultPrevented]);e.preventDefault();}
     });
   },{fresh,mode});
   await page.goto(asUrl);
   if(!fresh)await page.locator('#tab-me').tap();
   const id=fresh?'#setup-desk':'#m-desk';
   const el=page.locator(id);
   await el.waitFor({state:'visible'});
   const reveal=async elem=>elem.evaluate(node=>{
     const r=node.getBoundingClientRect();
     if(r.top<0||r.bottom>innerHeight-(node.id==='setup-desk'?0:80))
       node.scrollIntoView({block:'center',behavior:'instant'});
     const b=node.getBoundingClientRect();
     return [.16,.5,.84].every(f=>node.contains(document.elementFromPoint(b.left+b.width*.5,b.top+f*b.height)));
   });
   assert.ok(await reveal(el),'entry should be completely tappable');
   const b=await el.boundingBox();
   assert.ok(b&&b.width>118&&b.height>=43&&b.x>=0&&b.x+b.width<=width+1,JSON.stringify(b));
   assert.equal(await page.locator('.desk-entry:visible').count(),1);
   await page.screenshot({path:path.join(dest,(fresh?'setup':'me')+'-'+mode+'-'+width+'.png')});
   await el.tap();
   assert.deepEqual(await page.evaluate(()=>window.testTaps),[['sayless://pocketdesk/open',true,false]]);
   assert.equal(await page.evaluate(()=>document.querySelector('.appver').textContent.trim()),'SayLess · 0.4.0');
   if (!fresh) {
     assert.equal(await page.evaluate(()=>JSON.parse(STORE.get('homebound.sessions'))[0].messages[0].content),'晚餐计划');
     for(const row of await page.locator('#mepage .merow:visible').all()){
       assert.ok(await reveal(row),'inaccessible row '+await row.getAttribute('id'));
     }
     assert.ok(await reveal(page.locator('#m-screen')));
     await page.locator('#m-screen').tap();
     await page.locator('#setup.sec #blk-screen').waitFor({state:'visible'});
     assert.equal(await page.locator('#setup .desk-entry:visible').count(),0);
     assert.equal(await page.locator('#setup-desk').isVisible(),false);
   } else {
     assert.equal(await page.locator('#f-key').inputValue(),'');
   }
   console.log('Page',width,height,mode,id,JSON.stringify(b),'errors',errors);
   assert.deepEqual(errors,[]);
   await ctx.close();
 }
 }finally{await browser.close()}
})().catch(err=>{console.error(err.message);process.exitCode=1});



