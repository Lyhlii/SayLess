/* SayLess voice settings and exclusive playback. The model, player and request all belong to one read. */
(function(){
  'use strict';
  const $ = id=>document.getElementById(id);
  const get = (k,fallback='')=>S_get('homebound.read.'+k)||fallback;
  const set = (k,v)=>S_set('homebound.read.'+k,v);
  const opt = (el,key,label)=>{ const o=document.createElement('option');o.value=key;o.textContent=label;el.appendChild(o); };
  const names={local:'离线',system:'系统',cloud:'云端',custom:'自建'};
  const moods={normal:'自然',warm:'舒缓',fresh:'轻快'};
  const speechVoices=['alloy','nova','shimmer','echo','onyx','fable'];
  const original='今天过得怎么样？我在听，你慢慢说。';
  const stopIcon='<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="5" y="5" width="14" height="14" rx="3" fill="currentColor"/></svg>';
  const pauseIcon='<svg viewBox="0 0 24 24" aria-hidden="true"><path stroke="currentColor" stroke-width="4" stroke-linecap="round" d="M8 5v14m8-14v14"/></svg>';
  const playIcon='<svg viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M6 4.8q0-2.2 2-1l12 7q2 1.2 0 2.4l-12 7q-2 1.2-2-1z"/></svg>';
  let job=null, active=true, wave=[], devices=[], sample=false, selected='local', style='normal', rate=1, auto=false;
  let loaded=false;
  function config(){ return typeof cfg==='object'&&cfg?cfg:{}; }
  function base(){ return (config().base||'').replace(/\/+$/,''); }
  function models(){
    const c=config();
    return Array.from(new Set([c.tts].concat(c.ttsList||[]).filter(s=>typeof s==='string'&&s.trim())));
  }
  function model(){
    const hand=get('model');
    return hand==='manual'?get('manual').trim():models().includes(hand)?hand:models().find(m=>!/voice[-_]?clone/i.test(m))||models()[0]||get('manual');
  }
  function proto(){
    const p=get('protocol','auto');
    return p==='auto'?(/mimo|voice[-_]?clone/i.test(model())?'chat':'speech'):p;
  }
  function voice(){
    return proto()==='speech'?get('voice.speech','alloy'):(get('voice.chat')||S_get('homebound.voice')||'mimo_default');
  }
  function cloneModel(){
    return proto()==='chat' && /voice[-_]?clone/i.test(model());
  }
  function usingSample(){
    return selected==='cloud'&&sample&&cloneModel()&&get('clipGrant')===JSON.stringify([base(),model()]);
  }
  function formatRate(x){return x.toFixed(2).replace(/0$/,'')+'×'}
  function shortName(){
    if(selected==='cloud')return usingSample()?'录音音色':voice()==='mimo_default'?'默认音色':voice();
    return selected==='local'?'小雅':selected==='system'?'系统语音':'自建服务';
  }
  function profile(){
    if($('m-voice-summary'))$('m-voice-summary').textContent=shortName()+' · '+formatRate(rate);
    if($('chat-voice')){
      $('chat-voice').classList.toggle('on',auto);
      $('chat-voice').setAttribute('aria-pressed',String(auto));
      $('chat-voice').setAttribute('aria-label',(auto?'关闭':'开启')+'自动朗读');
    }
    $('v-auto').setAttribute('aria-checked',String(auto));
  }
  function paintNames(){
    const local=selected==='local';
    for(const k of Object.keys(names))$('v-'+k).hidden=k!==selected;
    const mark=(query,key,v)=>document.querySelectorAll(query).forEach(b=>{
      const on=b.dataset[key]===v;
      b.classList.toggle('on',on);b.setAttribute('aria-pressed',String(on));
    });
    mark('[data-engine]','engine',selected);
    mark('[data-style]','style',style);
    $('v-tag').textContent=names[selected]+'朗读';
    $('v-name').textContent=shortName();
    $('v-caption').textContent=local?'普通话 · '+moods[style]:selected==='cloud'?(model()||'请填写模型 ID'):selected==='system'?(get('device')||'手机默认中文音色'):'由你的服务合成';
    $('v-engine-hint').textContent=local?'无需联网':selected==='system'?'设备提供':'联网合成';
    $('v-source-info').textContent=({
      local:'随应用提供。朗读文字只在这台手机上合成。',
      system:'使用手机的中文语音包，部分音色可能需要联网。',
      cloud:'朗读文字将发给当前模型服务，可能按用量计费。无法连接时会切回离线朗读。',
      custom:'朗读文字会发给下方地址，连接失败时会切回离线朗读。'
    })[selected];
    $('v-rate').value=String(rate);
    $('v-rate').style.setProperty('--pos',((rate-.75)/.75*100)+'%');
    $('v-reset').textContent=formatRate(rate);
    profile();
  }
  function paintCloud(){
    const box=$('voice-picker');
    const chat=proto()==='chat';
    const ls=chat?MIMO_VOICES:speechVoices.map(id=>({id,name:id}));
    box.replaceChildren();
    for(const v of ls){
      const b=document.createElement('button');
      b.type='button'; b.textContent=v.name;
      const on=voice()===v.id&&!usingSample();
      b.classList.toggle('on',on); b.setAttribute('aria-pressed',String(on));
      b.onclick=()=>{stop();set('voice.'+proto(),v.id);set('clipGrant','');paintCloud();paintNames();};
      box.appendChild(b);
    }
    $('v-voice-type').textContent=chat?'Chat':'Audio Speech';
    $('v-custom-name').value=ls.some(v=>v.id===voice())?'':voice();
    $('v-clone-box').hidden=!sample&&!cloneModel();
    $('v-clip').hidden=!sample;
    $('voice-upload').hidden=!cloneModel();
    $('v-clone').hidden=!cloneModel();
    $('v-clone').textContent=usingSample()?'停用录音音色':'启用录音音色';
    $('voice-hint').textContent=usingSample()?'每次合成会把录音和文字发给已确认的模型服务。':
      sample?'本机有一段录音，未启用。仅在选择支持录音音色的模型并确认后才发送。':
      '请选 3 至 10 秒的 WAV 或 MP3，最多 8 MB。先保存在本机，启用前会单独确认。';
    $('voice-upload').textContent=sample?'更换录音':'选择本人或已获授权的录音';
  }
  function fillModels(){
    const m=$('v-model'),ls=models();
    m.replaceChildren();
    ls.forEach(id=>opt(m,id,id));opt(m,'manual','自己填写模型 ID');
    m.value=get('model')==='manual'||!ls.length?'manual':model();
    $('v-custom-model').hidden=m.value!=='manual';
    $('v-custom-model').value=get('manual');
    $('v-protocol').value=get('protocol','auto');
    paintCloud();
  }
  function fillDevices(){
    const el=$('v-sysvoice'); el.replaceChildren();
    opt(el,'','系统默认中文音色');
    try{devices=JSON.parse(window.TTS.voices()||'[]').sort((a,b)=>Number(a.network)-Number(b.network)||a.name.localeCompare(b.name));}
    catch(e){devices=[];}
    devices.forEach(v=>opt(el,v.name,v.name+' · '+(v.network?'联网':'本机')+' · '+v.locale));
    if(get('device')&&!devices.some(v=>v.name===get('device')))opt(el,get('device'),'上次选择的音色不可用，请重选');
    el.value=get('device');
  }
  function refresh(){
    if(!loaded)return;
    $('f-voiceurl').value=config().voiceUrl||'';
    fillModels();fillDevices();paintNames();
  }
  function changeEngine(next){
    stop();
    selected=next;set('engine',next);
    if(next==='system')fillDevices();
    if(next==='cloud')fillModels();
    paintNames();
  }
  function commitURL(){
    const c=config(),v=$('f-voiceurl').value.trim();
    if(c.base&&v!==(c.voiceUrl||'')){c.voiceUrl=v;saveCfg(c);}
  }
  function toggleAuto(){
    auto=!auto;set('auto',auto?'yes':'no');
    if(!auto&&job&&job.auto)stop();
    profile();
    toast(auto?'将朗读当前对话的新回复':'已关闭自动朗读');
  }
  function ack(j){return active&&j===job&&!document.hidden;}
  function flip(b,on){
    if(!b||b===$('v-play')||b===$('tts-diag'))return;
    b.classList.toggle('on',on);b.setAttribute('aria-pressed',String(on));
    b.setAttribute('aria-label',on?'停止朗读':'朗读这条回复');
    b.innerHTML=on?stopIcon+'<span>停止</span>':b.dataset.rest;
    const bubble=b.closest('.row');if(bubble)bubble.classList.toggle('reading',on);
  }
  function idle(){
    $('playing').hidden=true;
    $('voice-card').classList.remove('listening-now','suspended');
    $('v-play').setAttribute('aria-label','试听当前音色');
    $('v-play').innerHTML=playIcon;
    $('v-status').textContent='点播放试听';
    $('v-pause').hidden=true;
    $('v-note').textContent=original;
    wave.forEach(b=>b.classList.remove('lit'));
  }
  function releaseAudio(j){
    if(j.audio){
      const a=j.audio;
      a.onended=a.onerror=a.ontimeupdate=a.onplaying=a.onpause=null;
      try{a.pause();a.removeAttribute('src');a.load();}catch(e){}
      j.audio=null;
    }
    if(j.url)URL.revokeObjectURL(j.url);
    j.url='';
  }
  function stop(){
    const j=job;if(!j)return;
    job=null;
    clearTimeout(j.timer);clearTimeout(j.guard);
    if(j.controller)j.controller.abort();
    if(j.finish)j.finish();
    releaseAudio(j);
    try{if(j.bridge)j.bridge.stop();}catch(e){}
    try{if(j.synth)window.speechSynthesis.cancel();}catch(e){}
    if(j.phrase)j.phrase.classList.remove('now');
    flip(j.btn,false);idle();
  }
  function update(j,phase,progress){
    if(!ack(j))return;
    const playing=phase==='playing',paused=phase==='paused';
    const p=j.progress=Math.max(0,Math.min(1,Number(progress)||0));
    j.phase=phase;
    if(playing)j.started=true;
    const state=paused?'已暂停':playing?'正在朗读':j.index>0?'正在准备下一段':'正在准备声音';
    const detail=j.total>1?' · '+(j.index+1)+' / '+j.total:'';
    const allow=(playing||paused)&&!!(j.audio||j.bridge&&j.bridge.pause);
    if(j.preview){
      $('voice-card').classList.toggle('listening-now',playing);
      $('voice-card').classList.toggle('suspended',paused);
      $('v-status').textContent=state+detail;
      $('v-pause').hidden=!allow;
      $('v-pause').textContent=paused?'继续':'暂停';
      wave.forEach((v,i)=>v.classList.toggle('lit',i<wave.length*p));
      if(j.diag)$('tts-diag-out').textContent='离线朗读 · '+state+detail;
    }else{
      $('read-status').textContent=state+detail;
      $('read-progress').style.width=(p*100)+'%';
      const bar=$('playing');
      bar.classList.toggle('live',playing);bar.classList.toggle('preparing',!paused&&!playing);
      const b=$('read-pause');b.hidden=!allow;
      if(b.dataset.phase!==phase){
        b.dataset.phase=phase;b.innerHTML=paused?playIcon:pauseIcon;
        b.setAttribute('aria-label',paused?'继续朗读':'暂停朗读');
      }
      if(playing&&j.phrases&&j.phrases.length){
        const current=j.phrases.find(el=>Number(el.dataset.until)>p)||j.phrases[j.phrases.length-1];
        if(current!==j.phrase){if(j.phrase)j.phrase.classList.remove('now');current.classList.add('now');j.phrase=current;}
      }
    }
  }
  function pause(){
    const j=job;
    if(!j)return;
    const resume=j.phase==='paused';
    try{
      if(j.audio){if(resume)j.audio.play().catch(()=>{if(ack(j)){stop();toast('无法继续播放');}});else j.audio.pause();}
      else if(j.bridge){
        const ok=resume?j.bridge.resume():j.bridge.pause();if(ok!=='OK')return;
      }else return;
      update(j,resume?'playing':'paused',j.progress);
    }catch(e){if(ack(j))stop();}
  }

  function native(j,local){
    const t=j.bridge=local?window.TTSLOCAL:window.TTS;
    if(!t||!t.speak)throw new Error(local?'请在安卓版使用离线语音':'当前设备没有可用的系统语音');
    if(t.rate)t.rate(String(rate));
    if(local&&t.style)t.style(style);
    if(!local&&t.select&&t.select(get('device'))!=='OK')throw new Error('请检查系统语音包和音色');
    const text=local?Spoken.mandarin(j.text):j.text;
    if(!text.trim())throw new Error('这条消息没有可朗读的文字');
    const res=String(t.speak(text));
    if(res==='ERR:FOCUS')throw new Error('当前音频被占用，请稍后再试');
    if(res==='ERR:NOZH')throw new Error('缺少中文语音包，请在系统中安装');
    if(res!=='OK')throw new Error('声音还没准备好，请检查语音设置');
    let waiting=Date.now();
    return new Promise((resolve,reject)=>{
      j.finish=resolve;
      const poll=()=>{
        if(!ack(j))return resolve();
        try{
          const info=JSON.parse(String(t.check()));
          if(info.phase==='error')return reject(new Error(info.error||'语音播放失败'));
          if(info.phase==='done'||info.phase==='idle')return resolve();
          if(info.phase==='preparing'&&Date.now()-waiting>90000)return reject(new Error('准备语音超时'));
          if(info.phase!=='preparing')waiting=Date.now();
          j.index=info.index||0;j.total=info.total||1;
          update(j,info.phase,info.progress);
          j.timer=setTimeout(poll,info.phase==='paused'?350:145);
        }catch(e){reject(new Error('无法读取播放状态'));}
      };
      poll();
    });
  }
  async function webVoice(j){
    if(!window.speechSynthesis||!window.SpeechSynthesisUtterance)throw new Error('未找到系统中文语音');
    j.synth=true;
    const parts=Spoken.chunks(j.text,160);j.total=parts.length;
    for(const text of parts){
      if(!ack(j))return;
      await new Promise((resolve,reject)=>{
        j.finish=resolve;
        const u=new SpeechSynthesisUtterance(text);
        u.lang='zh-CN';u.rate=rate;
        u.onstart=()=>update(j,'playing',j.index/j.total);
        u.onboundary=e=>update(j,'playing',(j.index+e.charIndex/text.length)/j.total);
        u.onend=resolve; u.onerror=()=>reject(new Error('系统朗读失败'));
        speechSynthesis.speak(u);
      });
      j.index++;
    }
  }
  function remote(j){
    const custom=j.engine==='custom',c=config(),chat=proto()==='chat';
    const id=model(),timbre=voice(),sampleOn=usingSample();
    const ref=sampleOn?S_get('homebound.voiceclone'):'';
    const endpoint=custom?c.voiceUrl:base()+(chat?'/chat/completions':'/audio/speech');
    if(!endpoint||!/^https?:\/\/[^/]/i.test(endpoint))throw new Error('请先填写正确的语音服务地址');
    if(!custom&&!id)throw new Error('请先选择或填写语音模型');
    if(!custom&&cloneModel()&&!ref)throw new Error('请先启用录音音色，或换一个普通语音模型');
    if(!custom&&!ref&&/^data:|^https?:/i.test(timbre))throw new Error('请选择可用的音色 ID');
    const headers={'Content-Type':'application/json'};
    if(!custom)headers.Authorization='Bearer '+c.key;
    const parts=Spoken.chunks(j.text,custom?480:chat?280:550);
    j.total=parts.length;
    const getClip=async text=>{
      const body=custom?{text,text_lang:'zh',text_split_method:'cut0',media_type:'wav',streaming_mode:false}:
        chat?{model:id,messages:[{role:'user',content:''},{role:'assistant',content:text}],audio:{format:'wav',voice:ref||timbre}}:
        {model:id,input:text,voice:timbre};
      const response=await fetch(endpoint,{method:'POST',headers,body:JSON.stringify(body),signal:j.controller.signal,
        redirect:sampleOn?'error':'follow'});
      if(!response.ok)throw new Error('语音接口返回 '+response.status);
      if(!custom&&chat){
        const data=await response.json();
        const audio=(((data.choices||[])[0]||{}).message||{}).audio||{};
        const b64=audio.data||(audio.audio||{}).data;
        if(!b64)throw new Error('未收到语音');
        return b64ToBlob(b64,'audio/wav');
      }
      const blob=await response.blob();
      if(blob.size<64||/json|^text\//.test(blob.type))throw new Error('语音数据不可用');
      return blob;
    };
    return (async()=>{
      for(let i=0;i<parts.length;i++){
        if(!ack(j))return;
        j.index=i;
        update(j,'preparing',i/j.total);
        j.controller=new AbortController();
        j.guard=setTimeout(()=>j.controller.abort(),45000);
        const blob=await getClip(parts[i]);
        clearTimeout(j.guard);
        if(!ack(j))return;
        j.url=URL.createObjectURL(blob);
        const a=j.audio=new Audio(j.url);
        a.playbackRate=rate;a.preservesPitch=true;
        await new Promise((resolve,reject)=>{
          j.finish=resolve;
          j.guard=setTimeout(()=>reject(new Error('音频载入超时')),20000);
          const paint=phase=>update(j,phase,(i+(a.currentTime/a.duration||0))/parts.length);
          a.onplaying=()=>{clearTimeout(j.guard);paint('playing');};
          a.onpause=()=>{if(!a.ended)paint('paused');};
          a.ontimeupdate=()=>paint(a.paused?'paused':'playing');
          a.onended=resolve;a.onerror=()=>reject(new Error('音频格式不可用'));
          a.play().catch(()=>reject(new Error('音频播放失败')));
        });
        if(!ack(j))return;
        releaseAudio(j);
      }
    })();
  }
  async function speak(raw,btn,opts={}){
    const same=job&&job.btn===btn;
    stop();
    if(same||!active||document.hidden)return;
    const text=Spoken.clean(raw);
    if(!text){if(!opts.auto)toast('这条消息没有可朗读的文字');return;}
    const j=job={text,btn,engine:opts.diag?'local':selected,index:0,total:1,progress:0,...opts};
    if(j.preview){
      $('v-play').setAttribute('aria-label','停止试听');
      $('v-play').innerHTML=stopIcon;
      $('v-note').textContent=text;
    }else{
      const log=$('log');
      const bottom=log.scrollHeight-log.scrollTop-log.clientHeight<45;
      if(btn){
        btn.dataset.rest=btn.innerHTML;
        j.phrases=Array.from(btn.closest('.row').querySelectorAll('[data-until]'));
      }
      flip(btn,true);
      $('playing').hidden=false;
      if(bottom)log.scrollTop=log.scrollHeight;
    }
    update(j,'preparing',0);
    try{
      if(j.engine==='local')await native(j,true);
      else if(j.engine==='system')await (window.TTS?native(j,false):webVoice(j));
      else{
        const stream=remote(j);
        try{await stream;}
        catch(e){
          if(!ack(j))return;
          if(j.started||!window.TTSLOCAL)throw new Error(j.started?'语音播放中断，已停止':'无法连接语音服务');
          clearTimeout(j.guard);releaseAudio(j);
          toast('在线语音不可用，已改用小雅');
          $('v-note').textContent='本次使用离线音色小雅';
          j.index=0;j.total=1;
          await native(j,true);
        }
      }
      if(ack(j)&&j.diag)$('tts-diag-out').textContent='离线朗读完成';
    }catch(e){
      if(ack(j)){
        if(j.diag)$('tts-diag-out').textContent='离线朗读未完成';
        toast(/^[\u3400-\u9fff]/.test(e.message)?e.message:'语音播放失败，请检查设置');
      }
    }finally{if(j===job)stop();}
  }
  function readNew(row,raw){
    if(!auto||!row||job||!active||document.hidden||!document.body.classList.contains('view-chat')
        ||!$('setup').classList.contains('hide')||!row.isConnected||holding||voicing)return;
    const btn=row.querySelector('.speakbtn');
    if(btn)speak(raw,btn,{auto:true});
  }
  function foreground(on){
    active=on;
    if(!on)stop();
  }

  async function importSample(){
    const input=$('voice-file'),f=input.files&&input.files[0];input.value='';
    if(!f)return;
    if(f.size>8*1024*1024||f.size<1024)return toast('请使用 8 MB 以内的 WAV 或 MP3');
    const url=URL.createObjectURL(f);
    try{
      const data=new Uint8Array(await f.arrayBuffer());
      const prefix=String.fromCharCode(...data.slice(0,12));
      const wav=prefix.startsWith('RIFF')&&prefix.slice(8,12)==='WAVE';
      if(!wav&&!prefix.startsWith('ID3')&&!(data[0]===255&&(data[1]&224)===224))
        return toast('只支持 WAV 和 MP3 录音');
      const seconds=await new Promise((resolve,reject)=>{
        const a=new Audio(),timer=setTimeout(()=>reject(new Error()),8000);
        a.preload='metadata';
        a.onloadedmetadata=()=>{clearTimeout(timer);resolve(a.duration);};
        a.onerror=()=>{clearTimeout(timer);reject(new Error());};
        a.src=url;
      });
      if(!Number.isFinite(seconds)||seconds<2.95||seconds>10.1)return toast('请选一段 3 至 10 秒的录音');
      if(sample&&!await askConfirm('更换录音','原录音会从本机删除，新录音需重新启用。','更换',true))return;
      let binary='';
      for(let i=0;i<data.length;i+=16384)binary+=String.fromCharCode(...data.subarray(i,i+16384));
      stop();set('clipGrant','');
      if(!S_set('homebound.voiceclone','data:audio/'+(wav?'wav':'mpeg')+';base64,'+btoa(binary)))throw new Error();
      sample=true;paintCloud();paintNames();toast('录音已保存在本机，尚未启用');
    }catch(e){toast('无法读取录音，请检查文件后重试');}
    finally{URL.revokeObjectURL(url);}
  }
  async function grant(){
    stop();
    if(usingSample())set('clipGrant','');
    else{
      const where=base(),modelId=model();
      if(!/^https:\/\//i.test(where))return toast('请使用 HTTPS 接口发送录音');
      if(!await askConfirm('允许发送这段录音？','启用后，每次试听或朗读时，都会把录音和所读文字发给 '+where+' 的 '+modelId+' 模型。仅使用本人或已获授权的录音。','确认启用'))return;
      if(where!==base()||modelId!==model()||!sample||!cloneModel())return;
      set('clipGrant',JSON.stringify([where,modelId]));
    }
    paintCloud();paintNames();
  }
  function init(){
    if(loaded)return;
    loaded=true;
    sample=!!S_get('homebound.voiceclone');
    selected=Object.hasOwnProperty.call(names,get('engine'))?get('engine'):'local';
    style=Object.hasOwnProperty.call(moods,get('style'))?get('style'):'normal';
    rate=Math.max(.75,Math.min(1.5,Number(get('speed'))||1));
    auto=get('auto')==='yes';
    for(let i=0;i<56;i++){
      const b=document.createElement('i');
      const val=Math.abs(Math.sin(.42*i)*Math.cos(.17*i-.2))*.67+.23*Math.abs(Math.sin(i*1.14));
      b.style.height=Math.round(4+val*34)+'px';
      b.style.animationDelay=(-.062*i)+'s';
      wave.push(b);$('v-spectrum').appendChild(b);
    }
    document.querySelectorAll('[data-engine]').forEach(b=>b.onclick=()=>changeEngine(b.dataset.engine));
    document.querySelectorAll('[data-style]').forEach(b=>b.onclick=()=>{
      stop();style=b.dataset.style;set('style',style);paintNames();
    });
    $('v-model').onchange=e=>{stop();set('model',e.target.value);set('clipGrant','');fillModels();paintNames();};
    $('v-protocol').onchange=e=>{stop();set('protocol',e.target.value);set('clipGrant','');paintCloud();paintNames();};
    $('v-custom-model').oninput=e=>{stop();set('manual',e.target.value.trim());set('clipGrant','');paintCloud();paintNames();};
    $('v-custom-name').onchange=e=>{
      stop();set('voice.'+proto(),e.target.value.trim());set('clipGrant','');paintCloud();paintNames();
    };
    $('v-sysvoice').onchange=e=>{stop();set('device',e.target.value);paintNames();};
    $('v-sysinstall').onclick=()=>{stop();if(window.TTS&&TTS.installVoice)TTS.installVoice();else toast('请打开手机的系统语音设置');};
    $('v-rate').oninput=e=>{
      rate=Number(e.target.value);set('speed',rate);paintNames();
      if(job&&job.audio)job.audio.playbackRate=rate;
      else if(job)stop();
    };
    $('v-reset').onclick=()=>{$('v-rate').value='1';$('v-rate').oninput({target:$('v-rate')});};
    $('f-voiceurl').onchange=()=>{stop();commitURL();};
    $('v-auto').onclick=toggleAuto;
    $('chat-voice').onclick=toggleAuto;
    $('v-play').onclick=()=>{commitURL();speak(original,$('v-play'),{preview:true});};
    $('v-pause').onclick=pause;
    $('read-pause').onclick=pause;
    $('read-stop').onclick=stop;
    $('voice-upload').onclick=()=>{stop();$('voice-file').click();};
    $('voice-file').onchange=importSample;
    $('v-clone').onclick=grant;
    $('v-forget').onclick=async()=>{
      if(await askConfirm('删除录音','将从这台手机移除录音，并停用录音音色。','删除',true)){
        stop();set('clipGrant','');S_del('homebound.voiceclone');sample=false;paintCloud();paintNames();
      }
    };
    $('tts-diag').onclick=()=>speak('这是离线语音测试。',$('tts-diag'),{preview:true,diag:true});
    $('tts-beep').addEventListener('click',stop,true);
    document.addEventListener('visibilitychange',()=>{
      if(document.hidden)stop();else if(selected==='system')fillDevices();
    });
    window.addEventListener('pagehide',stop);
    document.addEventListener('play',ev=>{if(ev.target.tagName==='VIDEO')stop();},true);
    $('rec-test').addEventListener('click',stop,true);
    const checkView=()=>{
      if(!job)return;
      if(job.preview?$('setup').classList.contains('hide')||!$('blk-tone').classList.contains('on'):
          !document.body.classList.contains('view-chat')||!$('setup').classList.contains('hide'))stop();
    };
    const obs=new MutationObserver(checkView);
    for(const node of [document.body,$('setup'),$('blk-tone')])obs.observe(node,{attributes:true,attributeFilter:['class']});
    idle();refresh();
  }
  window.SayVoice={init,refresh,stop,speak,readNew,foreground,profile,commitURL};
})();

