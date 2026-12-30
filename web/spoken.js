/* Spoken copy only. Never change the message stored or sent to the conversation. */
(function(root){
  'use strict';
  function clean(value){
    const t=String(value||'')
      .replace(/\r\n?/g,'\n')
      .replace(/(?:```|~~~)[\s\S]*?(?:```|~~~|$)/g,'\n')
      .replace(/!\[([^\]]*)\]\([^\n)]*\)/g,'$1')
      .replace(/\[([^\]]+)\]\([^\n)]*\)/g,'$1')
      .replace(/(?:https?:\/\/|www\.)[^\s\u3000-\u9fff，。！？；、）]+/ig,'')
      .replace(/data:[a-z/]+;base64,[A-Za-z0-9+/=]+/ig,'')
      .replace(/^\s*(?:\|?[\s:|-]+\|[\s:|-]*|---+|\*\*\*+)\s*$/gm,'')
      .replace(/^[ \t]*(?:#{1,6}\s*|>\s*|[-*+•]\s+(?:\[[xX ]\]\s*)?|\d{1,2}[.)、]\s+)/gm,'')
      .replace(/([0-9０-９])\s*[~～]\s*(?=[-−]?[0-9０-９])/g,'$1到')
      .replace(/[*`~_#]/g,'').replace(/\s*\|\s*/g,'，')
      .replace(/[\u200b-\u200f\ufe0e\ufe0f\u20e3]/g,'')
      .replace(/[\u{1F000}-\u{1FAFF}\u2600-\u27BF]/gu,' ')
      .replace(/[ \t]+/g,' ').replace(/ *\n+ */g,'\n')
      .replace(/…+|\.{3,}/g,'，').replace(/[。？！；，、,.!?][，、\s]*\n/g,s=>s[0]+'\n')
      .replace(/([!！?？。])[!！?？。]+/g,'$1')
      .replace(/^[ \n，、。.,]+|[ \n，、]+$/g,'');
    return /[0-9a-zA-Z\u3400-\u9fff\u3040-\u30ff\uac00-\ud7af]/.test(t) ? t : '';
  }
  const digits='零一二三四五六七八九';
  const spell=n=>String(n).replace(/\d/g,d=>digits[+d]);
  function count(n){
    n=String(n);
    if(n.length>8 || /^0\d/.test(n)) return spell(n);
    let num=Number(n);
    if(num<10)return digits[num];
    if(num>=10000){
      const tail=num%10000;
      let s=count(Math.floor(num/10000))+'万';
      if(!tail)return s;
      return s+(tail<1000?'零':'')+(tail>=10&&tail<20?'一':'')+count(tail);
    }
    let out='', gap=false;
    for(let i=3;i>=0;i--){
      const d=Math.floor(num/Math.pow(10,i))%10;
      if(!d){if(out)gap=true; continue;}
      if(gap)out+='零';
      gap=false;
      if(!(d===1 && i===1 && !out))out+=digits[d];
      if(i)out+='十百千'[i-1];
    }
    return out;
  }
  function num(v){
    const [a,b]=String(v).split('.');
    return count(a)+(b?'点'+spell(b):'');
  }
  const units={km:'公里',m:'米',cm:'厘米',mm:'毫米',kg:'公斤',g:'克',mg:'毫克',ml:'毫升',l:'升',hz:'赫兹',khz:'千赫兹',h:'小时',min:'分钟',s:'秒',ms:'毫秒',gb:'吉字节',mb:'兆字节','°c':'摄氏度','℃':'摄氏度'};
  const names={sayless:'赛勒斯',ai:'诶爱',app:'应用',api:'接口',wifi:'无线网络',ok:'好的',hi:'嗨',hello:'你好',cpu:'处理器',gpu:'显卡',usb:'优艾斯比',pc:'电脑',id:'编号',pdf:'文档',ppt:'演示文稿',excel:'表格',android:'安卓',chatgpt:'查特吉皮提',gpt:'吉皮提',pro:'普若',www:'网站',km:'公里'};
  const alpha=['诶','比','西','迪','伊','艾弗','吉','诶吃','爱','杰','开','艾勒','艾姆','恩','欧','皮','丘','阿','艾斯','提','优','维','达不溜','艾克斯','歪','贼德'];
  // This VITS lexicon is Mandarin-only. Give numbers, units and acronyms a spoken form.
  function mandarin(s){
    return String(s)
      .replace(/[０-９]/g,d=>String.fromCharCode(d.charCodeAt(0)-65248))
      .replace(/(\d),(?=\d{3}(?:\D|$))/g,'$1')
      .replace(/(\d{4})[-/.年](\d{1,2})[-/.月](\d{1,2})日?(?!\d)/g,(_,y,m,d)=>spell(y)+'年'+count(+m)+'月'+count(+d)+'日')
      .replace(/(\d{4})年/g,(_,v)=>spell(v)+'年')
      .replace(/(\d{1,2})[:：]([0-5]\d)(?:[:：]([0-5]\d))?/g,(_,hh,mm,ss)=>
        count(+hh)+'点'+(mm==='00'&&!ss?'整':(mm[0]==='0'&&mm[1]!=='0'?'零':'')+count(+mm)+'分')+(ss?count(+ss)+'秒':''))
      .replace(/(\d{1,2})月(\d{1,2})(日|号)/g,(_,m,d,last)=>count(+m)+'月'+count(+d)+last)
      .replace(/(\d+)\s*[-–—~～至]\s*(?=[-−]?\d)/g,'$1到')
      .replace(/[-−]\s*(?=\d+(?:\.\d+)?\s*(?:℃|°c))/gi,'零下')
      .replace(/[-−](?=\d)/g,'负')
      .replace(/(\d+)\s*\/\s*(\d+)/g,(_,a,b)=>count(b)+'分之'+count(a))
      .replace(/([¥￥])\s*(\d+(?:\.\d+)?)/g,(_,c,n)=>num(n)+'元')
      .replace(/(\d+(?:\.\d+)?)\s*[%％]/g,(_,n)=>'百分之'+num(n))
      .replace(/(\d+(?:\.\d+)?)\s*(km|cm|mm|mg|kg|ml|ms|min|khz|hz|mb|gb|℃|°c|g|m|s|l|h)(?![a-z])/ig,(_,n,u)=>num(n)+units[u.toLowerCase()])
      .replace(/\d+(?:\.\d+)?/g,num)
      .replace(/wi-fi/ig,'wifi')
      .replace(/[a-zA-Z]+/g,w=>names[w.toLowerCase()]||w.toUpperCase().split('').map(l=>alpha[l.charCodeAt(0)-65]).join(''))
      .replace(/[「」“”‘’《》【】\[\]<>『』"']/g,'')
      .replace(/[（(]/g,'，').replace(/[）)]/g,'，')
      .replace(/[；;：:—]/g,'，').replace(/\./g,'。')
      .replace(/[,、，\s]*\n+/g,'。').replace(/[ ，,、]+([。！？?!])/g,'$1')
      .replace(/([。！？?!])[。 ，,、]+/g,'$1')
      .replace(/[ \t]+/g,'').replace(/[、，,]+/g,'，').replace(/^，+|，+$/g,'');
  }
  function chunks(s,limit){
    const result=[];
    while(s.length>limit){
      let end=limit;
      const prefix=s.slice(0,limit);
      const boundary=Math.max(...['。','？','！','\n','；','!','?'].map(x=>prefix.lastIndexOf(x)));
      if(boundary>limit*.28)end=boundary+1;
      else {
        const comma=Math.max(...['，','、',' ',','].map(x=>prefix.lastIndexOf(x)));
        if(comma>limit*.36)end=comma+1;
      }
      if(/[\ud800-\udbff]/.test(s.charAt(end-1)))end--;
      result.push(s.slice(0,end));
      s=s.slice(end);
    }
    if(s)result.push(s);
    return result;
  }
  const api={clean,mandarin,chunks};
  if(typeof module!=='undefined'&&module.exports)module.exports=api;
  else root.Spoken=api;
})(typeof window==='undefined'?globalThis:window);

