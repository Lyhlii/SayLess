package com.yu.pocket;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import org.json.JSONObject;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import okhttp3.*;
import okio.ByteString;

final class Session extends WebSocketListener {
    interface UI {
        void verify(String code);
        void authorized(boolean control,int seconds);
        void picture(Bitmap img,int w,int h,long bytes,int elapsed);
        void access(boolean control);
        void paused();
        void done(String reason, boolean retryable);
    }
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static final OkHttpClient CLIENT=new OkHttpClient.Builder()
        .connectTimeout(13,TimeUnit.SECONDS).readTimeout(20,TimeUnit.SECONDS)
        .pingInterval(12,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build();
    private volatile WebSocket socket;
    private volatile Wire crypto;
    private int retries;
    private final Runnable dial=()->{
        if(!this.closed.get())dialOnce();
    };
    private volatile boolean accepted;
    private final AtomicBoolean closed=new AtomicBoolean();
    private final UI ui;
    private final Pair pair;
    private int start;
    private long traffic;
    private volatile long lastReceived;
    private final Runnable monitor=new Runnable(){
        public void run(){
            if(closed.get())return;
            if(SystemClock.elapsedRealtime()-lastReceived>(accepted?22500:80000)){
                end("连接超时，请检查电脑端和网络",accepted);return;
            }
            if(accepted)send("ping");
            if(!closed.get())MAIN.postDelayed(this,5500);
        }
    };
    Session(Pair pair,UI ui){this.pair=pair;this.ui=ui;}
    void open(){
        lastReceived=SystemClock.elapsedRealtime();
        start=(int)lastReceived;
        dialOnce();
        MAIN.postDelayed(monitor,5500);
    }
    private void dialOnce(){
        Request req=new Request.Builder().url(pair.url).build();
        socket=CLIENT.newWebSocket(req,this);
    }
    private synchronized void message(String type,Object... fields){
        if(closed.get()||crypto==null)return;
        try{
            JSONObject o=new JSONObject().put("t",type);
            for(int i=0;i<fields.length;i+=2)o.put((String)fields[i],fields[i+1]);
            if(!socket.send(ByteString.of(crypto.send(o.toString()))))end("连接已断开",true);
        }catch(Exception e){end("连接已经失效，请重新扫码",false);}
    }
    void send(String type,Object... fields){if(accepted)message(type,fields);}
    void close(){
        if(accepted)message("bye");
        if(closed.compareAndSet(false,true)){
            MAIN.removeCallbacks(monitor);
            MAIN.removeCallbacks(dial);
            WebSocket s=socket;
            if(s!=null){s.close(1000,"done"); MAIN.postDelayed(s::cancel,750);}
        }
    }
    void end(String reason,boolean retry){
        if(closed.compareAndSet(false,true)){
            MAIN.removeCallbacks(monitor);
            if(socket!=null)socket.cancel();
            MAIN.post(()->ui.done(reason,retry));
        }
    }
    private void post(Runnable action){MAIN.post(()->{if(!closed.get())action.run();});}
    @Override public void onMessage(WebSocket ws,String text){end("配对服务不匹配",false);}
    @Override public void onMessage(WebSocket ws, ByteString incoming){
        if(closed.get())return;
        if(incoming.size()>4194352){end("画面超出上限",false);return;}
        try{
            lastReceived=SystemClock.elapsedRealtime();
            traffic+=incoming.size();
            if(crypto==null){
                synchronized(this){
                    socket=ws;
                    crypto=new Wire(pair.key,incoming.toByteArray());
                    if(!ws.send(ByteString.of(crypto.greeting)))throw new IllegalStateException();
                    message("hello","device",pair.device,"model",Build.MODEL==null?"Android":Build.MODEL);
                }
                return;
            }
            byte[] data=crypto.read(incoming.toByteArray());
            if(data[0]==1 && accepted && data.length>10){
                ByteBuffer b=ByteBuffer.wrap(data);
                final int w=b.getInt(1),h=b.getInt(5);
                if(w<1||h<1||w>32768||h>32768) throw new IllegalArgumentException();
                BitmapFactory.Options opts=new BitmapFactory.Options();
                opts.inJustDecodeBounds=true;
                BitmapFactory.decodeByteArray(data,9,data.length-9,opts);
                if(opts.outWidth<1||opts.outHeight<1||opts.outWidth>2048||opts.outHeight>2048
                    ||!"image/jpeg".equals(opts.outMimeType))throw new IllegalArgumentException();
                opts.inJustDecodeBounds=false;
                Bitmap image=BitmapFactory.decodeByteArray(data,9,data.length-9,opts);
                if(image==null)throw new IllegalArgumentException();
                long count=traffic;
                post(()->{
                    ui.picture(image,w,h,count,((int)SystemClock.elapsedRealtime()-start)/1000);
                    send("ack");
                });
                return;
            }
            if(data.length>2048)throw new IllegalArgumentException();
            JSONObject o=new JSONObject(new String(data,StandardCharsets.UTF_8));
            switch(o.getString("t")){
                case "verify":
                    final String code=o.getString("code");
                    if(accepted||!code.matches("[0-9]{6}"))throw new IllegalArgumentException();
                    post(()->ui.verify(code));break;
                case "ok":
                    if(accepted)throw new IllegalArgumentException();
                    final boolean ctrl=o.getBoolean("control");
                    final int seconds=o.getInt("seconds");
                    if(seconds<0||seconds>28800)throw new IllegalArgumentException();
                    accepted=true;post(()->ui.authorized(ctrl,seconds));break;
                case "access":
                    if(!accepted)throw new IllegalArgumentException();
                    final boolean now=o.getBoolean("control");post(()->ui.access(now));break;
                case "denied":end("电脑未同意配对，请在电脑前重新确认",false);break;
                case "paused":post(ui::paused);break;
                case "pong":break;
                default:throw new IllegalArgumentException();
            }
        }catch(Exception ex){end("无法验证这台电脑，请重新扫码",false);}
    }
    @Override public void onFailure(WebSocket s,Throwable e,Response response){
        if(!closed.get()&&pair.outside&&crypto==null&&retries<3
            &&(e instanceof java.net.UnknownHostException||e instanceof java.net.ConnectException||
               e instanceof java.net.SocketTimeoutException||response!=null&&response.code()>=500)){
            MAIN.postDelayed(dial,new int[]{3000,8000,12000}[retries++]);return;
        }
        end(accepted?"连接已中断":(pair.outside?"暂时连不上，请检查外出通道是否还开着":"请连接电脑所在的 Wi-Fi，并确认配对码有效"),true);
    }
    @Override public void onClosing(WebSocket s,int code,String reason){end("本次连接已结束",false);}
    @Override public void onClosed(WebSocket s,int code,String reason){end("电脑已断开",false);}
}
