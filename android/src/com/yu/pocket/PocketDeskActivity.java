package com.yu.pocket;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.Locale;
import java.text.SimpleDateFormat;
import java.util.Date;

public final class PocketDeskActivity extends Activity {
    private static final int BG=0xff091621, CARD=0xff112838, MINT=0xff64e7c3, INK=0xffebf6f7,
        MUTED=0xff9cb7c3, FAINT=0xff233e4e, WARM=0xffffc38b, F=-1, WRAP=-2;
    private static final String[] QUALITY={"省流","均衡","高清"};
    private FrameLayout root;
    private Vault vault;
    private Session session;
    private DeskView desk;
    private AlertDialog typing;
    private int epoch,quality;
    private boolean ready,controllable,live,paused,scanning;
    private TextView status,banner,notice,remaining,switcher;
    private LinearLayout home;
    private long expires;
    private final Handler timer=new Handler(Looper.getMainLooper());
    private final Runnable tick=new Runnable() {
        public void run(){
            long secs=(expires-System.currentTimeMillis())/1000;
            if(secs<1){if(!live)landing("授权时间已到，请重新扫码");return;}
            if(remaining!=null)remaining.setText("剩余 "+Math.max(1,(secs+59)/60)+" 分钟");
            timer.postDelayed(this,Math.min(secs,30)*1000);
        }
    };
    private int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private LinearLayout stack(boolean horiz){
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(horiz?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        l.setGravity(horiz?Gravity.CENTER_VERTICAL:Gravity.CENTER_HORIZONTAL);
        return l;
    }
    private void add(LinearLayout parent,View child,int height,int space){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(F,height>0?dp(height):height);
        lp.topMargin=dp(space);parent.addView(child,lp);
    }
    private GradientDrawable box(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private TextView label(String text,int sp,int color,boolean bold){
        TextView t=new TextView(this);t.setText(text);t.setTextSize(sp);t.setTextColor(color);
        t.setGravity(Gravity.CENTER);t.setLineSpacing(dp(2),1f);
        if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    private Button btn(String text,boolean active,Runnable onTap){
        Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setTextSize(15);
        b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(0);b.setMinimumHeight(0);
        b.setElevation(0f);b.setStateListAnimator(null);
        b.setPadding(dp(9),dp(6),dp(9),dp(6));b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(active?BG:INK);
        b.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x3371e3cc),box(active?MINT:FAINT,15),null));
        b.setOnClickListener(v->onTap.run());return b;
    }
    private LinearLayout card(){
        LinearLayout l=stack(false);l.setBackground(box(CARD,21));l.setPadding(dp(19),dp(18),dp(19),dp(18));return l;
    }
    private void toast(String body){Toast.makeText(this,body,Toast.LENGTH_SHORT).show();}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        root=new FrameLayout(this);root.setBackgroundColor(BG);
        if(Build.VERSION.SDK_INT>=30)root.setOnApplyWindowInsetsListener((v,win)->{
            Insets i=win.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(i.left,i.top,i.right,i.bottom);return win;
        });
        setContentView(root);vault=new Vault(this);
        quality=Math.max(0,Math.min(2,getPreferences(0).getInt("quality",1)));
        landing("");
    }
    private void disconnect(){
        epoch++;timer.removeCallbacks(tick);
        if(typing!=null){typing.dismiss();typing=null;}
        if(desk!=null){desk.clear();desk=null;}
        if(session!=null){session.close();session=null;}
        remaining=null;home=null;live=false;controllable=false;ready=false;paused=false;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);root.removeAllViews();
    }
    private void base(){
        LinearLayout nav=stack(true);
        nav.setPadding(dp(6),0,dp(20),0);
        TextView back=label("‹   SayLess",16,INK,false);
        back.setContentDescription("返回 SayLess");
        back.setPadding(dp(14),0,dp(14),0);
        back.setOnClickListener(v->{disconnect();finish();});
        nav.addView(back,new LinearLayout.LayoutParams(WRAP,dp(48)));
        TextView name=label("归航",16,MINT,true);
        name.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        nav.addView(name,new LinearLayout.LayoutParams(0,dp(48),1));
        root.addView(nav,new FrameLayout.LayoutParams(F,dp(54),Gravity.TOP));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
        FrameLayout.LayoutParams page=new FrameLayout.LayoutParams(F,F);
        page.topMargin=dp(54);root.addView(scroll,page);
        home=stack(false);home.setGravity(Gravity.CENTER);
        home.setPadding(dp(22),dp(4),dp(22),dp(26));
        scroll.addView(home,new FrameLayout.LayoutParams(Math.min(dp(500),getResources().getDisplayMetrics().widthPixels),WRAP,Gravity.CENTER_HORIZONTAL));
    }
    private void landing(String hint){
        disconnect();base();
        Pair saved=vault.read();
        if(!hint.isEmpty()){
            TextView m=label(hint,14,WARM,false);m.setPadding(dp(10),dp(10),dp(10),dp(10));
            m.setBackground(box(0xff352e2a,15));add(home,m,WRAP,18);
        }
        add(home,new Landing(this),saved==null?164:134,5);
        add(home,label(saved==null?"把电脑带在身边":"回到我的电脑",26,INK,true),WRAP,8);
        if(saved==null){
            add(home,label("打开电脑上的「归航」，选好网络和权限，再点「生成配对码」。",15,MUTED,false),WRAP,10);
            add(home,btn("扫描电脑配对码",true,this::scan),55,26);
            LinearLayout notes=card();
            add(notes,label("准备出门？",16,INK,true),WRAP,0);
            add(notes,label("出发前选「外出」，扫码并在电脑上允许。关闭手机 Wi-Fi 测试一次，确认流量能连再出门。",14,MUTED,false),WRAP,8);
            add(home,notes,WRAP,18);
        }else{
            expires=vault.until;
            LinearLayout notes=card();
            add(notes,label((saved.outside?"外出通道":"同一网络")+"  ·  授权至 "+new SimpleDateFormat("MM/dd HH:mm",Locale.CHINA).format(new Date(expires)),15,MINT,true),WRAP,0);
            add(notes,label("电脑端保持运行、联网且已解锁，才能继续使用。",14,MUTED,false),WRAP,9);
            add(notes,btn("重新连接",true,()->{if(expires>System.currentTimeMillis())connect(saved);else landing("请重新配对");}),53,17);
            add(home,notes,WRAP,21);timer.post(tick);
            add(home,btn("扫描新的配对码",false,this::scan),51,14);
            TextView forget=label("移除本机授权",14,MUTED,false);
            forget.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("移除连接信息？")
                .setMessage("这台手机将无法再重连。要再次使用，需要在电脑端结束授权并重新扫码。")
                .setNegativeButton("取消",null).setPositiveButton("移除",(a,b)->{vault.forget();landing("已移除手机上的连接信息");}).show());
            add(home,forget,50,5);
        }
        add(home,label("离开归航即断开  ·  画面不进入聊天",12,MUTED,false),WRAP,22);
    }
    private void scan(){
        if(scanning||isFinishing())return;
        scanning=true;
        timer.removeCallbacks(tick);
        startActivityForResult(new Intent(this,ScanActivity.class),18);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=18)return;
        scanning=false;
        if(result!=RESULT_OK||data==null){landing("");return;}
        try{connect(new Pair(data.getStringExtra("pair"),null));}
        catch(IllegalArgumentException ex){landing("请扫描电脑端「生成配对码」显示的二维码，安装码不能配对");}
    }
    private void connect(Pair pair){
        disconnect();base();int token=epoch;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        add(home,new Landing(this),148,18);
        banner=label("正在连接电脑",24,INK,true);add(home,banner,WRAP,13);
        notice=label(pair.outside?"正在通过外出通道建立加密连接":"正在通过局域网建立加密连接",15,MUTED,false);add(home,notice,WRAP,16);
        add(home,btn("取消连接",false,()->landing("")),52,30);
        session=new Session(pair,new Session.UI(){
            public void verify(String code){
                if(epoch!=token)return;
                banner.setText(code.substring(0,3)+"  "+code.substring(3));banner.setTextSize(35);banner.setTextColor(MINT);
                notice.setText("核对两端的 6 位数字。完全一致时，在自己的电脑上点「允许连接」。");
            }
            public void authorized(boolean ctrl,int seconds){
                if(epoch!=token)return;
                expires=System.currentTimeMillis()+seconds*1000L;
                if(!vault.save(pair,expires))toast("设备不支持保存密钥，本次断开后需重新扫码");
                live=true;controllable=ctrl;viewer();session.send("mode","quality",quality);timer.post(tick);
            }
            public void picture(Bitmap img,int w,int h,long bytes,int elapsed){
                if(epoch!=token||desk==null)return;
                desk.frame(img,w,h);paused=false;ready=true;inputState();
                status.setText(String.format(Locale.CHINA,"%s · %.1f MB",controllable?"可控制":"仅观看",bytes/1048576d));
            }
            public void access(boolean control){
                if(epoch!=token)return;
                controllable=control;inputState();
                status.setText(control?"可控制":"仅观看");toast(control?"电脑已开启键鼠操作":"电脑已切换为仅观看");
            }
            public void paused(){
                if(epoch!=token||desk==null)return;
                ready=false;paused=true;desk.clear();inputState();
            }
            public void done(String reason,boolean retryable){
                if(epoch==token)landing(reason);
            }
        });
        session.open();
    }
    private void inputState(){
        if(desk==null)return;
        desk.setInteractive(ready&&controllable);notice.setVisibility(ready?View.GONE:View.VISIBLE);
        if(!ready)notice.setText(paused?"共享已暂停\n请检查电脑是否锁屏或正在进行安全确认":"正在获取主屏画面…");
        if(!(ready&&controllable)&&typing!=null)typing.dismiss();
    }
    private void requireControl(Runnable action){
        if(!ready||desk==null){toast("请等待电脑画面");return;}
        if(!controllable){toast("当前仅观看，请在电脑端开启控制");return;}
        action.run();
    }
    private Button tool(LinearLayout line,String s,Runnable action){
        Button b=btn(s,false,action);b.setTextSize(14);b.setPadding(dp(13),0,dp(13),0);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(WRAP,dp(44));
        lp.rightMargin=dp(6);line.addView(b,lp);return b;
    }
    private void viewer(){
        root.removeAllViews();
        LinearLayout content=stack(false);root.addView(content,new FrameLayout.LayoutParams(F,F));
        LinearLayout top=stack(true);top.setPadding(dp(10),0,dp(3),0);
        status=label("主屏",13,MINT,true);status.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        top.addView(status,new LinearLayout.LayoutParams(0,WRAP,1.3f));
        remaining=label("",12,MUTED,false);top.addView(remaining,new LinearLayout.LayoutParams(0,WRAP,1));
        Button exit=btn("断开",false,()->landing("本次连接已断开"));exit.setTextSize(14);exit.setTextColor(WARM);
        top.addView(exit,new LinearLayout.LayoutParams(dp(62),dp(40)));
        add(content,top,48,0);
        FrameLayout screen=new FrameLayout(this);
        content.addView(screen,new LinearLayout.LayoutParams(F,0,1));
        desk=new DeskView(this);
        desk.setSink((kind,x,y,delta)->{
            if(session!=null&&live&&controllable&&ready)
                session.send("mouse","kind",kind,"x",x,"y",y,"delta",delta);
        });
        screen.addView(desk,new FrameLayout.LayoutParams(F,F));
        notice=label("",15,MUTED,false);screen.addView(notice,new FrameLayout.LayoutParams(F,WRAP,Gravity.CENTER));inputState();
        LinearLayout row=stack(true);row.setPadding(dp(7),dp(5),dp(1),dp(5));
        HorizontalScrollView bar=new HorizontalScrollView(this);bar.addView(row);bar.setHorizontalScrollBarEnabled(false);
        add(content,bar,55,0);
        Button keyboard=tool(row,"打字",()->requireControl(this::type));
        keyboard.setTextColor(MINT);
        switcher=tool(row,"直触",()->{
            desk.toggleMode();switcher.setText(desk.touchpad()?"触控板":"直触");
            toast(desk.touchpad()?"触控板模式，滑动移动鼠标":"直触模式，点击对应位置");
        });
        tool(row,"右键",()->requireControl(()->desk.click(true)));
        tool(row,"适应",()->desk.fit());
        Button q=tool(row,QUALITY[quality],()->{});
        q.setOnClickListener(v->{
            quality=(quality+1)%3;getPreferences(0).edit().putInt("quality",quality).apply();
            q.setText(QUALITY[quality]);if(session!=null)session.send("mode","quality",quality);
            toast(QUALITY[quality]+"画质");
        });
        tool(row,"手势",()->new AlertDialog.Builder(this).setTitle("在手机上操作电脑")
            .setMessage("直触模式下，轻点是左键，长按是右键，按住滑动可拖拽。\n\n触控板模式下，滑动移动指针，轻点点击，双击并滑动拖拽。\n\n双指捏合缩放。放大时双指滑动移动画面，原始大小下双指滑动滚动页面。\n\n先点电脑的输入框，再点「打字」。横拿手机能看得更清楚。")
            .setPositiveButton("知道了",null).show());
        tool(row,"放大",()->desk.zoomBy(1.5f));
        String[] names={"回车","退格","撤销","全选","复制","粘贴","Esc","Tab","←","↑","↓","→","Home","End","Del","空格"};
        String[] codes={"ENTER","BACKSPACE","UNDO","SELECTALL","COPY","PASTE","ESC","TAB","LEFT","UP","DOWN","RIGHT","HOME","END","DELETE","SPACE"};
        for(int i=0;i<names.length;i++){String key=codes[i];tool(row,names[i],()->requireControl(()->session.send("key","key",key)));}
    }
    private void type(){
        if(typing!=null&&typing.isShowing())return;
        EditText text=new EditText(this);text.setSingleLine(true);text.setHint("输入要写到电脑上的文字");
        text.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        text.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2048)});
        text.setImeOptions(EditorInfo.IME_ACTION_DONE|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        text.setSaveEnabled(false);text.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        typing=new AlertDialog.Builder(this).setTitle("输入到当前窗口").setView(text)
            .setPositiveButton("输入",null).setNeutralButton("回车",null).setNegativeButton("取消",null).create();
        AlertDialog dlg=typing;
        dlg.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        Runnable send=()->requireControl(()->{
            String value=text.getText().toString();
            if(value.length()==0||value.matches("(?s).*[\\p{Cc}\\u2028\\u2029].*")){text.setError("请填写一行文字");return;}
            session.send("text","value",value);text.setText("");dlg.dismiss();
        });
        dlg.setOnDismissListener(d->{text.setText("");if(typing==dlg)typing=null;});
        dlg.show();
        dlg.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->send.run());
        dlg.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener(v->requireControl(()->{
            if(text.length()>0){text.setError("先点「输入」，回车需单独发送");return;}
            session.send("key","key","ENTER");dlg.dismiss();
        }));
        text.setOnEditorActionListener((v,id,e)->{if(id==EditorInfo.IME_ACTION_DONE){send.run();return true;}return false;});
        text.requestFocus();
    }
    @Override public void onConfigurationChanged(Configuration cfg){
        super.onConfigurationChanged(cfg);
        if(home!=null){
            ViewGroup.LayoutParams lp=home.getLayoutParams();lp.width=Math.min(dp(500),getResources().getDisplayMetrics().widthPixels);home.setLayoutParams(lp);
        }
        root.requestApplyInsets();
    }
    @Override public void onBackPressed(){if(session!=null)landing("");else super.onBackPressed();}
    @Override protected void onStop(){
        if(session!=null)landing("离开应用后已断开");
        timer.removeCallbacks(tick);super.onStop();
    }
    @Override protected void onStart(){
        super.onStart();if(session==null&&vault.until>0){timer.removeCallbacks(tick);timer.post(tick);}
    }
    @Override protected void onDestroy(){disconnect();super.onDestroy();}
}
