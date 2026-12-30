/* Decorative art, safe message presentation and shared controls. All icons are local. */
(function(){
  'use strict';
  const $ = id=>document.getElementById(id);
  const icons={
    keyboard:'<rect x="1.5" y="5" width="21" height="14" rx="3"/><path d="M5 9h.1m3.3 0h.1m3.4 0h.1m3.4 0h.1m3.4 0h.1M5 12h.1m3.3 0h.1m3.4 0h.1m3.4 0h.1m3.4 0h.1M8 15h8"/>',
    search:'<circle cx="10.5" cy="10.5" r="6.8"/><path d="m16 16 4.5 4.5"/>',
    leaf:'<path d="M5 18C.5 8 10 4 20 3c1 10-1 19-12 16M3 21l12-12M10 14v-4M13 11h4"/>',
    book:'<path d="M12 6C8.7 4 6 3.5 2.5 4.5v14C6 17 9 18 12 20c3-2 6-3 9.5-1.5v-14C18 3.5 15 4 12 6Z M12 6v14"/>',
    case:'<rect x="2.5" y="6.5" width="19" height="14" rx="3"/><path d="M8 6V5c0-1 .4-2 2-2h4c1.6 0 2 1 2 2v1M3 11c5 2 13 2 18 0M12 12v3"/>',
    chat:'<path d="M4.6 15.9c-1-1.3-1.6-2.8-1.6-4.6C3 6.7 6.9 3 12 3s9 3.7 9 8.3-4 8.3-9 8.3c-1.7 0-3-.3-4.3-.9L3 20.5Z"/><path d="M8.2 11h.1m3.7 0h.1m3.7 0h.1" stroke-width="2.6"/>',
    note:'<path d="M14 4H6a3 3 0 0 0-3 3v11a3 3 0 0 0 3 3h11a3 3 0 0 0 3-3v-8M9 15l.6-3.4 8.8-8.8a1.8 1.8 0 0 1 2.5 2.6l-8.8 8.8Z"/>',
    mountain:'<path d="M2 19 9 7l4 7 3-5 6 10ZM6.5 11.5l2.2 1.2 2.3-1.4"/><circle cx="14.3" cy="4.7" r="1.7"/>',
    code:'<path d="M7.5 6 2 12l5.5 6m9-12 5.5 6-5.5 6M14 4l-4 16"/>',
    tea:'<path d="M3 9h14v5a6 6 0 0 1-6 6H9a6 6 0 0 1-6-6Zm14 1h1.7a3 3 0 0 1 0 6h-2M6 3v2m4-3v3m4-2v2"/>',
    check:'<rect x="3.5" y="3.5" width="17" height="17" rx="4"/><path d="m8 12 3 3 5.5-6"/>',
    pin:'<path d="m14 3 7 7-4.5 1-4 5.5-5-5L13 7Zm-4 11-7 7"/>',
    sliders:'<circle cx="9" cy="7" r="3"/><circle cx="15" cy="17" r="3"/><path d="M3 7h3m6 0h9M3 17h9m6 0h3"/>',
    eye:'<path d="M2 12c5-9 15-9 20 0-5 9-15 9-20 0Z"/><circle cx="12" cy="12" r="3"/>',
    crossed:'<path d="M2.5 12q2-3.5 5.3-5M12 5.5q6 .1 9.5 6.5-1.1 2.1-3 3.5M5 15c2.8 3.3 7 4 10.1 2.9M3 3l18 18"/>',
    plus:'<path d="M5 12h14M12 5v14"/>',
    music:'<path d="M8 17V6l12-3v12M8 10l12-3"/><ellipse cx="5" cy="17.5" rx="3" ry="2.5"/><ellipse cx="17" cy="15.5" rx="3" ry="2.5"/>',
    close:'<path d="m6 6 12 12M6 18 18 6"/>',
    trash:'<path d="M3.5 6h17M9 6V3.5h6V6M6 6l1 14h10l1-14M10 10v6m4-6v6"/>',
    down:'<path d="m6 9 6 6 6-6"/>',
    spark:'<path d="M14 14c-5.2 0-7 2-7 7 0-5-2-7-6-7 4 0 6-2 6-7 0 5 1.8 7 7 7Zm8-8c-3 0-5 2-5 5 0-3-2-5-5-5 3 0 5-2 5-5 0 3 2 5 5 5Z"/>'
  };
  function icon(id){
    return '<svg aria-hidden="true" focusable="false" width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.85" stroke-linecap="round" stroke-linejoin="round">'+icons[id]+'</svg>';
  }
  /* A folded glider over water. The same motif appears in the remote desktop connection screen. */
  const landscape='<svg class="sky" aria-hidden="true" viewBox="0 0 206 112" fill="none" xmlns="http://www.w3.org/2000/svg">'+
    '<circle class="day" cx="156" cy="35" r="23" fill="#ffce78"/>'+
    '<g class="night" fill="#ffdd97"><path d="M167 13a23 23 0 1 0 11 35 23 23 0 0 1-11-35Z"/><path d="M185 13l1.5 4.5L191 19l-4.5 1.5L185 25l-1.5-4.5L179 19l4.5-1.5ZM68 26l1.6 4.4L74 32l-4.4 1.6L68 38l-1.6-4.4L62 32l4.4-1.6Z"/></g>'+
    '<g class="clouds" fill="currentColor"><path d="M18 45h39c-1-4-4-6-8-6-4-11-17-10-19 0-7-2-11 0-12 6ZM143 74h50c-2-4-7-6-12-5-4-14-23-13-25-1-7-2-11 1-13 6Z"/></g>'+
    '<path d="M13 93q43 8 97-11c40-14 57-8 96 10v20H0Z" fill="currentColor" opacity=".10"/>'+
    '<path d="M16 101c53-29 85 10 140-13 17-7 32-13 50-13v37H7Z" fill="currentColor" opacity=".18"/>'+
    '<path d="M4 108q54-13 95-7c58 8 76-6 107-8v19H0Z" fill="currentColor" opacity=".24"/>'+
    '<path d="M17 81c13-23 51-9 43 2-10 13-27-2-12-14 11-10 30-2 43-16" stroke="currentColor" opacity=".65" stroke-width="1.7" stroke-linecap="round" stroke-dasharray="3 5"/>'+
    '<g class="glider"><path d="M68 33 151 12 96 50Z" fill="var(--aero-light)"/><path d="M96 50 151 12 100 68Z" fill="var(--aero-dark)"/>'+
    '<path d="m100 68 18-12-14-8Z" fill="var(--accent)"/><path d="m104 48 47-36-16 55Z" fill="var(--aero)"/>'+
    '<path d="m68 33 83-21-47 36" stroke="white" opacity=".45" stroke-linejoin="round"/></g>'+
    '<path class="day" d="M53 15q5 0 7 4 3-4 8-4M175 49q4 0 6 3 2-3 6-3" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" opacity=".75"/></svg>';
  const inks={gold:'#08735d',cyan:'#006e86',blue:'#35618f',indigo:'#5152a7',purple:'#784b9b',pink:'#9a446d',
    orange:'#994428',amber:'#845705',green:'#446c36',teal:'#346e70',mono:'#655e57',ash:'#505665'};
  const mix=(x,y,n)=>{
    const a=Number.parseInt(x.slice(1),16),b=Number.parseInt(y.slice(1),16);
    return '#'+[16,8,0].map(k=>Math.round((a>>k&255)*(1-n)+(b>>k&255)*n).toString(16).padStart(2,'0')).join('');
  };
  function theme(t,mode){
    const dark=mode==='dark',ink=inks[t.id]||inks.gold;
    const c=dark?mix(t.warm,'#ffffff',.24):ink;
    const r=document.documentElement;
    const bg=dark?'#101a20':'#f5f8f7',panel=dark?'#1a282f':'#ffffff';
    const vars={accent:c,'on-accent':dark?'#0c2626':'#ffffff',tint:mix(panel,c,dark?.13:.09),
      'tint-2':mix(panel,c,dark?.21:.16),'user':mix(panel,t.warm,dark?.25:.35),
      'aero':mix(ink,t.warm,dark?.83:.44),'aero-light':mix(t.warm,'#ffffff',dark?.08:.18),
      'aero-dark':mix(ink,'#072e3c',.53),'land':mix(panel,t.warm,dark?.08:.2),
      warm:c,'warm-2':c,'warm-soft':mix(panel,c,.08),'wash-2':mix(panel,c,.10),
      field:mix(panel,c,dark?.075:.055)};
    Object.keys(vars).forEach(n=>r.style.setProperty('--'+n,vars[n]));
    document.querySelector('meta[name="theme-color"]').setAttribute('content',bg);
  }
  function decorate(el,s){
    const title=s.title||'',fallback=['chat','spark','tea','note','book','mountain'];
    const topic=[[/工作|项目|周报|开会|会议|汇报|简历|面试|方案|职场/,'case'],
      [/旅行|游|行程|公园|路线|露营|周末|徒步|假期|海边/,'mountain'],[/书|学习|英语|考试|数学|课|论文|复习|读/,'book'],
      [/食|吃|餐|菜|饭|咖啡|烤|茶/,'tea'],[/写|文案|邮件|笔记|灵感|故事|画/,'note'],
      [/清单|待办|提醒|安排|时间表/,'check'],[/歌|音乐|乐队|钢琴/,'music'],[/花|园|植物|健康|运动|跑步|锻炼|睡/,'leaf'],
      [/代码|程序|开发|脚本|编程|调试|api|python/i,'code']].find(p=>p[0].test(title));
    el.dataset.topic=topic?topic[1]:fallback[Array.from(title).reduce((a,c)=>a+c.charCodeAt(0),0)%fallback.length];
    el.innerHTML=icon(el.dataset.topic);
  }
  function list(kw,count){
    $('list-count').textContent=count?count+' 条':'';
    $('list-title').textContent=kw?'搜索结果':'最近对话';
    $('clear-q').hidden=!$('q').value;
  }
  function emptyList(box,query){
    const row=document.createElement('div');row.className='nosess';
    if(query){
      row.innerHTML='<span class="empty-ico">'+icon('search')+'</span><h2>没有匹配的对话</h2><p>换个关键词试试，或者返回全部对话。</p><button class="pill">清空搜索</button>';
      row.querySelector('button').onclick=()=>$('clear-q').click();
    }else{
      row.innerHTML=landscape+'<h2>还没有对话</h2><p>从第一个问题开始吧。</p><button class="pill">开始聊天</button>';
      row.querySelector('button').onclick=()=>$('newbtn').click();
    }
    box.appendChild(row);
  }
  function blank(el){
    const box=document.createElement('div');box.className='empty';
    box.innerHTML=landscape+'<h2>想从哪里开始？</h2><p>选个话题，或者直接告诉我。</p>';
    const suggestions=[['check','整理待办','帮我把这些事整理成待办清单，按轻重缓急排序：'],
      ['note','帮我写一段话','请帮我写一段自然、简短的话，用来'],
      ['tea','聊聊今天','今天我想和你聊聊']];
    const picks=document.createElement('div');picks.className='starters';
    for(const [ic,label,txt] of suggestions){
      const b=document.createElement('button');b.type='button';
      b.innerHTML=icon(ic)+'<span>'+label+'</span>';
      b.onclick=()=>{
        if(document.body.classList.contains('voice'))leaveVoiceMode();
        const t=$('t');if(!t.value.trim())t.value=txt;
        t.dispatchEvent(new Event('input',{bubbles:true}));t.focus();t.setSelectionRange(t.value.length,t.value.length);
      };
      picks.appendChild(b);
    }
    box.appendChild(picks);el.appendChild(box);
  }
  function inline(host,text){
    // User and service text never becomes HTML, even inside emphasis or code.
    const re=/(\*\*[^*\r\n]{1,2048}\*\*|\x60[^\x60\r\n]{1,1024}\x60)/g;
    let pos=0,hit;
    while((hit=re.exec(text))){
      if(hit.index>pos)host.appendChild(document.createTextNode(text.slice(pos,hit.index)));
      const n=hit[0][0]==='*'?2:1,el=document.createElement(n===2?'strong':'code');
      el.textContent=hit[0].slice(n,-n);host.appendChild(el);pos=re.lastIndex;
    }
    if(pos<text.length)host.appendChild(document.createTextNode(text.slice(pos)));
  }
  function message(raw){
    const box=document.createElement('span');box.className='spk';
    const parts=[];let total=0;
    const blocks=String(raw).split(/(\x60{3}[\s\S]*?\x60{3})/);
    blocks.forEach((s,i)=>{
      if(!s)return;
      if(i%2){
        const code=document.createElement('code');
        code.className='block-code';code.textContent=s.slice(3,-3).replace(/^[A-Za-z0-9_+#.-]*\r?\n/,'').trimEnd();
        box.appendChild(code);return;
      }
      const phrases=s.match(/[^。！？!?\n]+[。！？!?]*|[。！？!?]+|\n+/g)||[s];
      for(const token of phrases){
        if(!token.trim()){box.appendChild(document.createTextNode(token));continue;}
        const part=document.createElement('span');
        let value=token;
        if(/^#{1,6}\s/.test(value)){part.className='subhead';value=value.replace(/^#{1,6}\s+/,'');}
        value=value.replace(/^(\s*)[-*] /,'$1• ');
        inline(part,value);box.appendChild(part);
        total+=Math.max(1,part.textContent.length);
        parts.push([part,total]);
      }
    });
    for(const [el,n] of parts)el.dataset.until=String(n/total);
    return box;
  }
  function refreshDate(){
    const today=new Date(),h=today.getHours();
    $('h-date').textContent=(today.getMonth()+1)+'月'+today.getDate()+'日 · 星期'+'日一二三四五六'[today.getDay()];
    $('h-line').textContent=h<5?'夜深了':h<11?'早上好':h<14?'中午好':h<18?'下午好':'晚上好';
  }
  function init(){
    const sizes=Array.from(document.querySelectorAll('#size-options [data-size]'));
    const choose=size=>{
      if(!sizes.some(b=>b.dataset.size===size))size='16';
      document.documentElement.style.setProperty('--chat-size',size+'px');
      sizes.forEach(b=>{
        const current=b.dataset.size===size;
        b.classList.toggle('on',current);
        b.setAttribute('aria-pressed',String(current));
      });
    };
    choose(S_get('homebound.chatSize'));
    sizes.forEach(b=>b.onclick=()=>{choose(b.dataset.size);S_set('homebound.chatSize',b.dataset.size);});
    document.querySelectorAll('.scenic,.brand').forEach(el=>el.insertAdjacentHTML('beforeend',landscape));
    $('search-ico').innerHTML=icon('search');
    $('clear-q').onclick=()=>{$('q').value='';$('q').dispatchEvent(new Event('input',{bubbles:true}));};
    $('pick').innerHTML=icon('plus');$('rc-close').innerHTML=icon('close');
    $('edit-push').innerHTML=icon('sliders');
    $('edit-push').onclick=()=>window.__openSection('push');
    const key=$('f-key'),button=$('reveal-key');
    function conceal(hide){
      key.type=hide?'password':'text';
      button.innerHTML=icon(hide?'eye':'crossed');
      button.setAttribute('aria-label',hide?'显示密钥':'隐藏密钥');
      button.setAttribute('aria-pressed',String(!hide));
    }
    button.onclick=()=>conceal(key.type==='text');
    conceal(true);
    function status(){
      const offline=$('st').classList.contains('off');
      $('me-status').textContent=offline?'连接不可用':'已连接';
      $('me-status').parentElement.classList.toggle('off',offline);
    }
    status();
    new MutationObserver(status).observe($('st'),{attributes:true,attributeFilter:['class']});
    new MutationObserver(()=>{
      if($('setup').classList.contains('hide'))conceal(true);
    }).observe($('setup'),{attributes:true,attributeFilter:['class']});
    document.addEventListener('visibilitychange',()=>{
      if(document.hidden){conceal(true);return;}
      refreshDate();if(document.documentElement.dataset.mode!==effectiveMode())applyTheme();
    });
    refreshDate();
    let lastDay=new Date().getDate(),lastHour=new Date().getHours();
    setInterval(()=>{
      const now=new Date();
      if(lastHour===now.getHours()&&lastDay===now.getDate())return;
      lastHour=now.getHours();lastDay=now.getDate();refreshDate();
      if(modePref()==='auto'&&document.documentElement.dataset.mode!==effectiveMode())applyTheme();
    },60000);
    $('q').addEventListener('keydown',e=>{if(e.key==='Enter'&&!e.isComposing)e.target.blur();});
    $('log').addEventListener('click',e=>{if(e.target===$('log'))$('t').blur();});
    for(const b of document.querySelectorAll('.tab')){
      const set=()=>b.setAttribute('aria-current',b.classList.contains('on')?'page':'false');
      new MutationObserver(set).observe(b,{attributes:true,attributeFilter:['class']});set();
    }
  }
  window.SayUI={icon,landscape,init,theme,emptyList,decorate,list,message,blank};
})();
