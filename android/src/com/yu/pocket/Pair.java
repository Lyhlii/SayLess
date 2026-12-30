package com.yu.pocket;

import java.util.Base64;
import java.security.SecureRandom;
import java.util.regex.*;

final class Pair {
    private static final Pattern CODE=Pattern.compile("pocketdesk://pair\\?v=1&h=([a-z0-9.:-]{1,140})&k=([A-Za-z0-9_-]{43})");
    private static final Pattern LOCAL=Pattern.compile("([1-9][0-9]{0,2})\\.(0|[1-9][0-9]{0,2})\\.(0|[1-9][0-9]{0,2})\\.(0|[1-9][0-9]{0,2}):([1-9][0-9]{3,4})");
    final String raw,device,url,host;
    final boolean outside;
    final byte[] key;
    Pair(String raw, String savedId) {
        if(raw==null||raw.length()>320)throw new IllegalArgumentException();
        Matcher matcher=CODE.matcher(raw);
        if(!matcher.matches())throw new IllegalArgumentException();
        this.raw=raw; host=matcher.group(1);
        outside=host.matches("[a-z0-9][a-z0-9-]{1,61}[a-z0-9]\\.trycloudflare\\.com");
        if(!outside){
            Matcher loc=LOCAL.matcher(host);
            if(!loc.matches())throw new IllegalArgumentException();
            int x=Integer.parseInt(loc.group(1)),y=Integer.parseInt(loc.group(2)),z=Integer.parseInt(loc.group(3)),
                a=Integer.parseInt(loc.group(4)),p=Integer.parseInt(loc.group(5));
            if(!(x==10||x==192&&y==168||x==172&&y>=16&&y<=31||x==127&&y==0&&z==0&&a==1)
                ||y>255||z>255||a>255||p<1024||p>65535)throw new IllegalArgumentException();
        }
        url=(outside?"wss://":"ws://")+host+"/v1";
        key=Base64.getUrlDecoder().decode(matcher.group(2));
        if(key.length!=32||!encode(key).equals(matcher.group(2)))throw new IllegalArgumentException();
        if(savedId==null){
            byte[] token=new byte[32];new SecureRandom().nextBytes(token);
            device=encode(token);
        }else{
            if(!savedId.matches("[A-Za-z0-9_-]{43}"))throw new IllegalArgumentException();
            device=savedId;
        }
    }
    static String encode(byte[] bytes){return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);}
}
