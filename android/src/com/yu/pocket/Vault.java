package com.yu.pocket;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

final class Vault {
    static final String ALIAS="pocketdesk.link.1";
    final SharedPreferences store;
    Vault(Context context){store=context.getSharedPreferences("private-link",Context.MODE_PRIVATE);}
    private SecretKey key(boolean create)throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(ALIAS))return (SecretKey)ks.getKey(ALIAS,null);
        if(!create)throw new IllegalStateException();
        KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setKeySize(256)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }
    boolean save(Pair pair,long expiry){
        try{
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(true));
            byte[] b=c.doFinal((expiry+"\n"+pair.device+"\n"+pair.raw).getBytes(StandardCharsets.UTF_8));
            store.edit().clear().putString("iv",Pair.encode(c.getIV())).putString("v",Pair.encode(b)).apply();
            return true;
        }catch(Exception ex){forget();return false;}
    }
    long until;
    Pair read(){
        if(!store.contains("iv"))return null;
        try{
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,Base64.getUrlDecoder().decode(store.getString("iv",""))));
            String[] p=new String(c.doFinal(Base64.getUrlDecoder().decode(store.getString("v",""))),StandardCharsets.UTF_8).split("\n",3);
            until=Long.parseLong(p[0]);
            if(until>System.currentTimeMillis())return new Pair(p[2],p[1]);
        }catch(Exception ignored){}
        forget();return null;
    }
    void forget(){store.edit().clear().apply();until=0;}
}
