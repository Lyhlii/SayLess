package com.yu.pocket;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import javax.crypto.*;
import javax.crypto.spec.*;
import java.util.Arrays;
import java.security.GeneralSecurityException;

final class Wire {
    private final SecretKeySpec in,out;
    final byte[] greeting=new byte[32];
    private long reads,writes;
    Wire(byte[] key,byte[] salt) throws GeneralSecurityException {
        if(key.length!=32||salt.length!=32)throw new GeneralSecurityException();
        Mac hmac=Mac.getInstance("HmacSHA256");
        new java.security.SecureRandom().nextBytes(greeting);
        hmac.init(new SecretKeySpec(ByteBuffer.allocate(64).put(salt).put(greeting).array(),"HmacSHA256"));
        byte[] prk=hmac.doFinal(key);
        hmac.init(new SecretKeySpec(prk,"HmacSHA256"));
        // RFC 5869, one 32-byte block, domain-separated by direction
        in=new SecretKeySpec(hmac.doFinal("pocketdesk/v1/desktop\001".getBytes(StandardCharsets.US_ASCII)),"AES");
        out=new SecretKeySpec(hmac.doFinal("pocketdesk/v1/phone\001".getBytes(StandardCharsets.US_ASCII)),"AES");
        Arrays.fill(prk,(byte)0);
    }
    private static byte[] apply(int mode,SecretKeySpec key,long seq,byte[] bytes) throws GeneralSecurityException{
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode,key,new GCMParameterSpec(128,ByteBuffer.allocate(12).putInt(0).putLong(seq).array()));
        return cipher.doFinal(bytes);
    }
    byte[] read(byte[] b)throws GeneralSecurityException{return apply(Cipher.DECRYPT_MODE,in,reads++,b);}
    byte[] send(String s)throws GeneralSecurityException{return apply(Cipher.ENCRYPT_MODE,out,writes++,s.getBytes(StandardCharsets.UTF_8));}
}
