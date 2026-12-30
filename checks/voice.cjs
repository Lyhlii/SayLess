'use strict';
// Browser integration with synthetic speech, disposable preferences and mock API responses.
const assert=require('node:assert/strict');
const fs=require('node:fs'),path=require('node:path');
const {pathToFileURL}=require('node:url');
const {chromium}=require('playwright');
const source=path.resolve(process.argv[2]||path.join(__dirname,'..','web','index.html'));
const speech=require(path.join(path.dirname(source),'spoken.js'));
const chrome=[process.env.CHROME_BIN,'C:/Program Files/Google/Chrome/Application/chrome.exe',
 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe'].find(p=>p&&fs.existsSync(p));
function wave(seconds){
  const sr=8000,n=2*sr*seconds,b=Buffer.alloc(44+n);
  b.write('RIFF');b.writeUInt32LE(36+n,4);b.write('WAVEfmt ',8);
  b.writeUInt32LE(16,16);b.writeUInt16LE(1,20);b.writeUInt16LE(1,22);
  b.writeUInt32LE(sr,24);b.writeUInt32LE(2*sr,28);
  b.writeUInt16LE(2,32);b.writeUInt16LE(16,34);b.write('data',36);b.writeUInt32LE(n,40);
  for(let i=0;i<n;i+=2)b.writeInt16LE(Math.round(180*Math.sin(i*.22)),44+i);
  return b;
}
function spoken(){
  let input='## 海边\n**散步**，读[笔记](https://test.invalid/p)。🙂\n```js\nlet skip = 1;\n```\n结束。';
  let clean=speech.clean(input);
  assert(!/skip|http|🙂|[#*`]/.test(clean));
  assert.match(clean,/散步，读笔记。/);
  assert.equal(speech.clean('```code```'),'');
  assert.equal(speech.mandarin('2026-12-30 08:05，3.5km，75%，￥20。'),'二零二六年十二月三十日八点零五分，三点五公里，百分之七十五，二十元。');
  assert.equal(speech.mandarin(speech.clean('预报 -5℃，5~10km，−3.4%，-1.2kg。')),'预报零下五摄氏度，五到十公里，负百分之三点四，负一点二公斤。');
  const article='句号。'.repeat(90)+'慢一点，明天再见！'.repeat(120)+'最后一句。';
  let parts=speech.chunks(article,280);
  assert.equal(parts.join(''),article);
  assert(parts.every(x=>x.length<=280&&x.length>0));
  console.log('PASS spoken text, numerals and long content');
}
function bridges({clip,ref}){
  localStorage.clear();
  const kv=new Map();
  const now=Date.now();
  kv.set('homebound.cfg',JSON.stringify({name:'SayLess',base:'https://test.invalid/v1',key:'test-placeholder',
    model:'basic',chatList:['basic'],ttsList:['tts-1','mimo-v2-tts','mimo-voiceclone'],stt:'whisper-1'}));
  kv.set('homebound.sessions',JSON.stringify(['甲','乙'].map((title,i)=>({id:'s'+i,title,
    createdAt:now-60000,updatedAt:now-10000*i,messages:[
    {role:'user',content:'打个招呼',at:now-10000},
    {role:'assistant',content:i?'第二次。':'**第一次**。明天早上 08:05 出发。',at:now-5000}]}))));
  kv.set('homebound.voiceclone','data:audio/wav;base64,'+ref);
  window.STORE={get:k=>kv.get(k)||'',set:(k,v)=>{kv.set(k,v);return 'OK';},del:k=>kv.delete(k),ok:()=>true};
  window.HB={version:()=>'0.4.0'};
  const qa=window.qa={calls:[],speeches:[],audio:'ok',chat:'今天去海边散步吧。记得防晒。',pending:[],rec:0,cancel:0,asr:'本机听到这句话',sys:false,fin:true};
  const speaker=name=>{
    const state={phase:'idle',index:0,total:2,progress:.4,ready:true,chinese:true};
    return {
      state,ok:()=>true,voices:()=>JSON.stringify([{name:'普通话甲',locale:'zh-CN',network:false}]),
      select:n=>{state.voice=n;return 'OK';},style:v=>{state.style=v;return 'OK';},
      rate:v=>{state.rate=v;return 'OK';},check:()=>JSON.stringify(state),
      speak:text=>{qa.speeches.push({name,text,style:state.style,voice:state.voice,rate:state.rate});
        state.phase='playing';return 'OK';},
      pause:()=>{state.phase='paused';return 'OK';},resume:()=>{state.phase='playing';return 'OK';},
      stop:()=>{state.phase='idle';return 'OK';}
    };
  };
  window.TTSLOCAL=speaker('local');window.TTS=speaker('system');
  window.REC={level:()=>55,micOK:()=>true,micState:()=>'granted',startRec:()=>{qa.rec++;return 'OK';},stopRec:()=>clip,
    cancelRec:()=>{qa.cancel++;return 'OK';}};
  window.ASR={available:()=>qa.sys,start:()=>'OK',stop:()=>'OK',cancel:()=>'OK',
    finished:()=>qa.fin,result:()=>qa.fin?'最后识别的内容':'还没识别完'};
  window.ASRLOCAL={begin:()=>String(qa.rec),poll:()=>qa.asr,cancel:()=>qa.cancel++};
  window.fetch=async(url,o={})=>{
    const fd=o.body instanceof FormData;
    const body=fd?{model:o.body.get('model'),file:!!o.body.get('file')}:JSON.parse(o.body||'{}');
    const req={url,body,headers:o.headers||{},aborted:false};
    qa.calls.push(req);
    const json=data=>new Response(JSON.stringify(data),{status:200,headers:{'Content-Type':'application/json'}});
    if(o.signal)o.signal.addEventListener('abort',()=>{req.aborted=true;});
    if(url.endsWith('/models'))return json({data:['basic','tts-1','mimo-v2-tts','mimo-voiceclone','whisper-1'].map(id=>({id}))});
    if(fd)return json({text:'在线识别的内容'});
    if(body.audio||url.endsWith('/audio/speech')||body.text_lang){
      if(qa.audio==='fail')return new Response('unavailable',{status:503});
      if(qa.audio==='stall')await new Promise(r=>qa.pending.push(r));
      if(body.audio)return json({choices:[{message:{audio:{data:clip}}}]});
      const bin=Uint8Array.from(atob(clip),c=>c.charCodeAt(0));
      return new Response(bin,{headers:{'Content-Type':'audio/wav'}});
    }
    return json({choices:[{message:{content:qa.chat}}]});
  };
}
(async()=>{
  spoken();
  const browser=await chromium.launch({executablePath:chrome,headless:true,
    args:['--disable-background-networking','--autoplay-policy=no-user-gesture-required','--mute-audio']});
  let page;
  const errors=[];
  try {
    const ctx=await browser.newContext({viewport:{width:390,height:844},isMobile:true,hasTouch:true,locale:'zh-CN'});
    await ctx.route(/^https?:/,r=>{errors.push('unexpected network');return r.abort();});
    page=await ctx.newPage();page.setDefaultTimeout(4500);
    page.on('pageerror',e=>errors.push(e.message));
    await page.addInitScript(bridges,{clip:wave(1).toString('base64'),ref:wave(4).toString('base64')});
    const tap=s=>page.locator(s).tap(),get=f=>page.evaluate(f),wait=f=>page.waitForFunction(f);
    const direct=(id='s0')=>page.evaluate(id=>openSession(id),id);
    const load=()=>page.goto(pathToFileURL(source).href);
    const profile=async name=>{await tap('#tab-me');await tap('#m-'+name);};
    const back=async()=>{await tap('#setup-back');await page.locator('#m-voice').waitFor({state:'visible'});};
    const send=async text=>{await page.locator('#t').fill(text);await tap('#s');await wait(()=>!document.querySelector('#s').disabled);};
    const mic=async(cancel=false)=>{
      let rect=await page.locator('#holdbar').boundingBox();
      await page.mouse.move(rect.x+rect.width/2,rect.y+rect.height/2);
      await page.mouse.down();
      assert(await page.locator('#rec-live').isVisible());
      if(cancel){
        assert.equal(await page.locator('#rec-bars .lit').count(),10);
        await get(()=>{press.began=performance.now()-51000;drawMeter(press);});
        assert.match(await page.locator('#rec-state').innerText(),/还可录/);
        await page.mouse.move(rect.x+rect.width/2,rect.y-85,{steps:5});
        assert.equal(await page.locator('#rec-state').innerText(),'松开取消录音');
      }
      await page.mouse.up();
      assert(await page.locator('#rec-live').isHidden());
    };
    await load();await direct();
    assert.equal(await get(()=>qa.speeches.length),0);
    await tap('.speakbtn');
    await wait(()=>document.querySelector('#playing.live')&&document.querySelector('.spk .now'));
    assert.equal(await get(()=>qa.speeches[0].text),'第一次。明天早上八点零五分出发。');
    await tap('#read-pause');await wait(()=>TTSLOCAL.state.phase==='paused');
    await tap('#read-pause');await wait(()=>TTSLOCAL.state.phase==='playing');
    await tap('#read-stop');assert(await get(()=>document.querySelector('#playing').hidden));
    assert.equal(await get(()=>document.querySelectorAll('.spk .now').length),0);
    await tap('#chat-voice');
    await direct('s1');assert.equal(await get(()=>qa.speeches.length),1);
    await get(()=>{qa.chat='秋天到了。'.repeat(56)+'这是最后一句。';});
    await send('说说秋天');
    await wait(()=>qa.speeches.length>1);
    assert.equal(await get(()=>qa.speeches.length),2);
    assert((await get(()=>qa.speeches.at(-1).text)).endsWith('这是最后一句。'));
    await get(()=>SayVoice.foreground(false));
    assert.equal(await get(()=>TTSLOCAL.state.phase),'idle');
    await get(()=>SayVoice.foreground(true));
    await page.locator('#t').fill('甲的草稿');
    await direct('s0');assert.equal(await page.locator('#t').inputValue(),'');
    await page.locator('#t').fill('另外一份');await direct('s1');
    assert.equal(await page.locator('#t').inputValue(),'甲的草稿');
    await direct('s0');assert.equal(await page.locator('#t').inputValue(),'另外一份');
    assert.equal(await get(()=>qa.speeches.length),2);
    console.log('PASS tap read, pause, stop, long new reply, background and per-chat draft isolation');
    await load();await profile('voice');
    await tap('[data-style=warm]');
    await get(()=>{const e=document.getElementById('v-rate');e.value='1.25';e.dispatchEvent(new Event('input',{bubbles:true}));});
    await tap('#v-play');await wait(()=>TTSLOCAL.state.phase==='playing');
    assert.equal(await get(()=>qa.speeches.at(-1).style),'warm');
    assert.equal(await get(()=>qa.speeches.at(-1).rate),'1.25');
    await tap('#v-pause');await wait(()=>TTSLOCAL.state.phase==='paused');
    await tap('#v-pause');await wait(()=>TTSLOCAL.state.phase==='playing');
    await tap('[data-engine=system]');
    assert.equal(await get(()=>TTSLOCAL.state.phase),'idle');
    await page.selectOption('#v-sysvoice','普通话甲');
    await tap('#v-play');
    assert.equal(await get(()=>qa.speeches.at(-1).voice),'普通话甲');
    await tap('#v-pause');assert.equal(await get(()=>TTS.state.phase),'paused');
    await tap('#v-play');assert.equal(await get(()=>TTS.state.phase),'idle');
    await tap('[data-engine=cloud]');
    await page.selectOption('#v-model','tts-1');
    await tap('#v-play');await wait(()=>document.getElementById('v-status').textContent.includes('正在朗读'));
    assert.equal(await get(()=>qa.calls.at(-1).url),'https://test.invalid/v1/audio/speech');
    assert.equal(await get(()=>qa.calls.at(-1).body.voice),'alloy');
    assert.equal(await get(()=>qa.calls.at(-1).body.input),'今天过得怎么样？我在听，你慢慢说。');
    await tap('#v-pause');await wait(()=>document.getElementById('v-status').textContent.includes('已暂停'));
    await tap('#v-play');
    await page.selectOption('#v-model','mimo-v2-tts');
    await tap('#v-play');await wait(()=>document.getElementById('v-status').textContent.includes('正在朗读'));
    assert.equal(await get(()=>qa.calls.at(-1).url),'https://test.invalid/v1/chat/completions');
    assert.equal(await get(()=>qa.calls.at(-1).body.audio.voice),'mimo_default');
    await tap('#v-play');await page.selectOption('#v-model','mimo-voiceclone');
    const before=await get(()=>qa.calls.length);
    await tap('#v-play');
    assert.equal(await get(()=>qa.calls.length),before);
    await tap('#v-clone');await tap('#dlg-cancel');
    await tap('#v-play');
    assert.equal(await get(()=>qa.calls.length),before);
    await tap('#v-clone');await tap('#dlg-ok');
    await tap('#v-play');
    await wait(()=>document.getElementById('v-status').textContent.includes('正在朗读'));
    assert.equal(await get(()=>qa.calls.length),before+1);
    assert(await get(()=>qa.calls.at(-1).body.audio.voice.startsWith('data:audio/wav;base64,')));
    await tap('#v-play');
    await get(()=>{cfg.base='https://other.invalid/v1';SayVoice.refresh();});
    await tap('#v-play');assert.equal(await get(()=>qa.calls.length),before+1);
    await tap('#v-forget');await tap('#dlg-ok');
    await wait(()=>!STORE.get('homebound.voiceclone'));
    await page.locator('#voice-file').setInputFiles({name:'speech.wav',mimeType:'audio/wav',buffer:wave(4)});
    await wait(()=>STORE.get('homebound.voiceclone').startsWith('data:audio/wav;base64,'));
    await tap('#v-play');
    assert.equal(await get(()=>qa.calls.length),before+1);
    await tap('[data-engine=custom]');
    await page.locator('#f-voiceurl').fill('http://synth.invalid/tts');
    await tap('#v-play');
    await wait(()=>document.getElementById('v-status').textContent.includes('正在朗读'));
    const req=await get(()=>qa.calls.at(-1));
    assert.equal(req.url,'http://synth.invalid/tts');
    assert(!req.headers.Authorization&&!req.body.audio&&req.body.text_lang==='zh');
    await tap('#v-play');
    await get(()=>{qa.audio='stall';});
    await tap('#v-play');await wait(()=>qa.pending.length===1);
    const n=await get(()=>qa.speeches.length);
    await tap('#v-play');
    assert(await get(()=>qa.calls.at(-1).aborted));
    await get(()=>{qa.pending.shift()();qa.audio='fail';});
    await tap('#v-play');await wait(()=>TTSLOCAL.state.phase==='playing');
    assert.equal(await get(()=>qa.speeches.length),n+1);
    await back();
    assert.equal(await get(()=>TTSLOCAL.state.phase),'idle');
    console.log('PASS offline style and rate, selected device voice, cloud protocols, sample consent and deletion, stop and fallback');
    await load();await profile('stt');
    await tap('[data-send=review]');await page.selectOption('#rec-path','local');
    await back();await direct();
    await get(()=>{qa.sys=true;qa.calls=[];});
    await tap('#mic');await mic(true);
    assert.equal(await get(()=>qa.cancel),1);
    assert.equal(await get(()=>qa.calls.length),0);
    await mic();
    await wait(()=>document.getElementById('t').value==='本机听到这句话');
    assert.equal(await get(()=>qa.calls.length),0);
    assert.equal(await get(()=>qa.rec),2);
    await page.fill('#t','');
    await get(()=>{qa.asr='ERR:missing';});await tap('#mic');await mic();
    assert.equal(await get(()=>qa.calls.length),0);
    assert.equal(await page.locator('#dlg.on').count(),0);
    await get(()=>{qa.asr='';});await mic();
    await wait(()=>document.querySelector('.recognizing'));
    await direct('s1');await get(()=>{qa.asr='不属于这个会话';});
    await page.waitForTimeout(330);
    assert.equal(await page.locator('#t').inputValue(),'');
    assert.equal(await get(()=>qa.calls.length),0);
    await get(()=>showList());await profile('stt');
    assert.equal(await page.locator('#rec-path').inputValue(),'local');
    await page.selectOption('#rec-path','auto');await back();await direct();
    await get(()=>{qa.sys=false;qa.asr='ERR:no match';qa.calls=[];});
    await tap('#mic');await mic();await tap('#dlg-cancel');
    assert.equal(await get(()=>qa.calls.length),0);
    await mic();await tap('#dlg-ok');
    await wait(()=>document.getElementById('t').value==='在线识别的内容');
    assert.equal(await get(()=>qa.calls.length),1);
    assert.equal(await get(()=>qa.calls[0].url),'https://test.invalid/v1/audio/transcriptions');
    await page.fill('#t','');await get(()=>{qa.sys=true;qa.fin=false;});
    await tap('#mic');await mic();await page.waitForTimeout(360);
    assert.equal(await page.locator('#t').inputValue(),'');
    await get(()=>qa.fin=true);await wait(()=>document.getElementById('t').value==='最后识别的内容');
    assert.equal(await get(()=>qa.calls.length),1);
    await load();await direct();
    await tap('#mic');await mic();await wait(()=>!document.getElementById('s').disabled);
    await wait(()=>document.getElementById('log').textContent.includes('本机听到这句话'));
    assert.equal(await get(()=>qa.speeches.length),0);
    assert.equal(await get(()=>JSON.parse(STORE.get('homebound.sessions')).flatMap(s=>s.messages).filter(m=>m.content==='本机听到这句话').length),1);
    console.log('PASS swipe cancel, local only, review before send, switch during recognition, online opt-in, final transcript only, single send');
    assert.deepEqual(errors,[]);
  } catch(e) {
    if(page)console.error('UI state',await page.evaluate(()=>({body:document.body.className, notices:document.querySelector('#toast')?.textContent,
     replies:document.querySelectorAll('.speakbtn').length,reads:qa.speeches.length,requests:qa.calls.map(c=>c.url),setup:document.querySelector('#setup')?.className})),errors);
    throw e;
  } finally {await browser.close();}
})().catch(err=>{console.error(err.stack);process.exitCode=1;});
