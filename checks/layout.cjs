'use strict';
// Visual and navigation checks on the actual local assets. Credentials and messages are synthetic.
const assert=require('node:assert/strict');
const fs=require('node:fs'),path=require('node:path');
const {chromium}=require('playwright');
const source=require('node:url').pathToFileURL(path.resolve(process.argv[2]||path.join(__dirname,'..','web','index.html'))).href;
const chrome=[process.env.CHROME_BIN,'C:/Program Files/Google/Chrome/Application/chrome.exe',
  'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe'].find(p=>p&&fs.existsSync(p));
function inject(){
  localStorage.clear();
  const kv=new Map();
  kv.set('homebound.mode','light');
  kv.set('homebound.cfg',JSON.stringify({name:'长名称测试'.repeat(10),base:'https://test.invalid/v1',key:'test-placeholder',model:'basic',chatList:['basic']}));
  const now=Date.now();
  kv.set('homebound.sessions',JSON.stringify(['一段很长的标题'.repeat(45),'海边'].map((title,i)=>({
    id:'s'+i,title,pinned:i===0,updatedAt:now-i*10000,createdAt:now-600000,messages:[
      {role:'user',content:i?'周末旅行':'a'.repeat(190),at:now-100000},
      {role:'assistant',content:i?'天气不错。':'## 标题\n**重点**。这是一段文字。\n```js\n'+'const x = 1;'.repeat(90)+'\n```\n<script>window.bad=true</script>\n<img src=x onerror=window.bad=true>',at:now-60000}
    ]}))));
  window.STORE={get:k=>kv.get(k)||'',set:(k,v)=>{kv.set(k,v);return 'OK';},del:k=>kv.delete(k),ok:()=>true};
  window.HB={version:()=>'0.4.0'};
  window.fetch=async()=>new Response('{"data":[{"id":"basic"}]}',{status:200,headers:{'Content-Type':'application/json'}});
}
function ratio([a,b]){
  const l=rgb=>rgb.match(/\d+/g).slice(0,3).reduce((sum,c,i)=>{
    const v=c/255;
    return sum+((v<.04045)?v/12.92:Math.pow((v+.055)/1.055,2.4))*[.2126,.7152,.0722][i];
  },.05);
  return Math.max(l(a)/l(b),l(b)/l(a));
}
async function run(browser,w,h,palette){
  const ctx=await browser.newContext({viewport:{width:w,height:h},isMobile:true,hasTouch:true,locale:'zh-CN',reducedMotion:'reduce'});
  const errors=[];
  await ctx.route(/^https?:/,r=>r.abort());
  const page=await ctx.newPage();
  page.setDefaultTimeout(4200);
  page.on('pageerror',err=>errors.push(err.message));
  const el=sel=>page.locator(sel).first();
  const tap=sel=>el(sel).tap();
  const see=sel=>el(sel).waitFor({state:'visible'});
  const inside=async sel=>{
    await see(sel);
    const ok=await el(sel).evaluate(e=>{
      e.scrollIntoView({block:'center',behavior:'instant'});
      const b=e.getBoundingClientRect();
      return b.left>=-1&&b.right<=innerWidth+1&&b.top>=-1&&b.bottom<=innerHeight+1&&
        e.contains(document.elementFromPoint(b.x+b.width/2,b.y+b.height/2));
    });
    assert(ok,'off-screen control '+sel+' at '+w+'x'+h);
  };
  await page.addInitScript(inject);
  await page.goto(source);
  await see('.srow');
  assert.equal(await page.locator('.srow').count(),2);
  await el('#q').fill('周末旅行');
  assert.equal(await page.locator('.srow').count(),1);
  assert.equal(await el('.srow .stitle').innerText(),'海边');
  await tap('#clear-q');
  assert.equal(await page.locator('.srow').count(),2);
  await tap('#tab-me');await tap('#m-look');
  assert.equal(await page.locator('#swatches button').count(),12);
  if(palette){
    let min=100;
    for(let mode=1;mode<=2;mode++){
      await tap('#modes button:nth-child('+mode+')');
      for(let i=1;i<=12;i++){
        await tap('#swatches button:nth-child('+i+')');
        const colors=await page.evaluate(()=>{
          const style=getComputedStyle(document.documentElement);
          const probe=document.createElement('div');document.body.appendChild(probe);
          const rgb=k=>{probe.style.color=style.getPropertyValue('--'+k);return getComputedStyle(probe).color;};
          const pairs=[['text','user'],['text','panel'],['dim','bg'],['accent','panel'],['accent','tint'],
            ['on-accent','accent'],['faint','field']].map(([a,b])=>[rgb(a),rgb(b)]);
          probe.remove();return pairs;
        });
        const contrast=Math.min(...colors.map(ratio));
        assert(contrast>=4.5,[mode,i,contrast,JSON.stringify(colors)].join(' '));
        min=Math.min(min,contrast);
      }
    }
    console.log('PASS 24 palettes, min tested text contrast '+min.toFixed(2));
  }
  for(const size of [14,16,18,20]){
    await tap('[data-size="'+size+'"]');
    assert.equal(await el('#size-preview').evaluate(e=>getComputedStyle(e).fontSize),size+'px');
  }
  await tap('#sec-done');await see('#m-hist');await tap('#m-hist');await see('.dayrow');
  assert.equal(await el('#hdate').innerText(),'聊天记录');
  await tap('.dayrow');await see('.hmsg');
  assert.equal(await el('.hmsg').evaluate(e=>getComputedStyle(e).fontSize),'20px');
  await tap('#hback');await see('.dayrow');await tap('#hback');
  await see('#tab-talk');await tap('#tab-talk');await tap('.srow');await see('#bar');
  assert.equal(await el('.bub').evaluate(e=>getComputedStyle(e).fontSize),'20px');
  assert.equal(await el('#t').evaluate(e=>getComputedStyle(e).fontSize),'20px');
  assert.equal(await page.evaluate(()=>!!window.bad),false);
  assert.equal(await page.locator('.bub script,.bub img').count(),0);
  assert.equal(await page.locator('.bub strong').count(),1);
  assert(await el('.block-code').evaluate(e=>e.scrollWidth>e.clientWidth));
  assert(await el('#log').evaluate(e=>e.scrollWidth<=e.clientWidth+1));
  assert.equal(await page.locator('.row.ai').count(),1);
  await inside('#s');await inside('#back');
  await tap('#t');await el('#t').fill('第一行\n第二行\n第三行\n第四行\n第五行');
  await page.setViewportSize({width:w,height:Math.min(320,Math.round(h*.58))});
  await inside('#s');await inside('#t');
  await page.setViewportSize({width:w,height:h});
  await tap('#back');await see('#newbtn');
  await tap('#newbtn');await see('.starters button');
  await tap('.starters button');
  assert((await el('#t').inputValue()).length>0);
  assert(!(await el('#s').isDisabled()));
  await tap('#back');await tap('#tab-me');
  for(const id of ['voice','stt','screen','backup','perm','push','model']){
    await tap('#m-'+id);await inside('#setup-back');
    if(id==='backup'){
      const gap=await page.evaluate(()=>document.querySelector('#sec-done').getBoundingClientRect().top-document.querySelector('#f-clear').getBoundingClientRect().bottom);
      assert(gap>=14);
    }
    if(id==='voice'){
      await inside('#v-play');
      for(const src of ['system','cloud','custom','local']){
        await tap('[data-engine="'+src+'"]');await see('#v-'+src);
        assert.equal(await page.locator('#v-local:visible,#v-system:visible,#v-cloud:visible,#v-custom:visible').count(),1);
        assert(await el('#setup').evaluate(e=>e.scrollWidth<=e.clientWidth+1));
      }
    }
    await inside(id==='model'?'#f-go':'#sec-done');
    await tap('#setup-back');await see('#m-'+id);
  }
  assert.deepEqual(errors,[]);
  console.log('PASS '+w+'x'+h+' search, sizes, safe formatting, navigation, keyboard, starters, settings and voice controls');
  await ctx.close();
}
(async()=>{
  const browser=await chromium.launch({executablePath:chrome,headless:true,args:['--disable-background-networking']});
  try{for(const dims of [[390,844,true],[320,640,false],[740,360,false]])await run(browser,...dims);}
  finally{await browser.close();}
})().catch(err=>{console.error(err);process.exitCode=1;});

