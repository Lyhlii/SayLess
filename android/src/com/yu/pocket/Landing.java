package com.yu.pocket;

import android.content.Context;
import android.graphics.*;
import android.view.View;

final class Landing extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    Landing(Context c){super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
    void rect(float l,float t,float r,float b,float radius,int color){
        p.setColor(color);draw.drawRoundRect(l,t,r,b,radius,radius,p);
    }
    void line(float x,float y,float a,float b,float w,int color){
        p.setStrokeWidth(w);p.setColor(color);draw.drawLine(x,y,a,b,p);
    }
    void dot(float x,float y,float r,int color){p.setColor(color);draw.drawCircle(x,y,r,p);}
    Canvas draw;
    @Override protected void onDraw(Canvas c){
        draw=c;
        float scale=Math.min(getWidth()/320f,getHeight()/175f);
        c.save();c.translate((getWidth()-320f*scale)/2,(getHeight()-175f*scale)/2);c.scale(scale,scale);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setShader(new RadialGradient(161,90,115,0xff1a454e,0x00133542,Shader.TileMode.CLAMP));
        c.drawRect(0,0,320,175,p);p.setShader(null);
        int mint=0xff64e7c3, navy=0xff091621;
        for(int i=0;i<36;i++)dot(22+(i*79)%275,10+(i*127)%142,i%5==1?1.7f:0.85f,0x4777cfc2);
        line(47,150,275,150,1,0xff264557);
        rect(134,126,151,145,3,0xff476978);
        rect(111,143,175,149,3,0xff91b7bf);
        rect(51,25,234,130,10,0xffa3cccf);
        rect(54,28,231,127,7,navy);
        rect(58,32,227,121,5,0xff133749);
        dot(110,69,18,0xffffbf72);
        Path path=new Path();
        path.moveTo(59,95);path.lineTo(98,73);path.lineTo(144,99);path.lineTo(183,61);path.lineTo(226,89);path.lineTo(226,118);path.lineTo(59,118);path.close();
        p.setColor(0xff235662);c.drawPath(path,p);
        path.reset();path.moveTo(59,110);path.lineTo(104,92);path.lineTo(128,101);path.lineTo(169,80);path.lineTo(226,112);path.lineTo(226,118);path.lineTo(59,118);path.close();
        p.setColor(0xff32847e);c.drawPath(path,p);
        line(77,47,105,47,2,0xff638e98);line(77,53,92,53,2,0xff638e98);
        rect(209,65,257,153,9,0xff9eeddb);
        rect(212,68,254,150,6,navy);
        rect(215,71,251,146,5,0xff15404b);
        rect(226,70,240,74,2,navy);
        line(228,141,238,141,2,0xff99babf);
        for(int i=0;i<18;i++){
            double t=i/17d;
            dot((float)(154+t*73),(float)(80-32*Math.sin(t*3.14)+t*24),1.5f,mint);
        }
        dot(233,109,10,0xff2a706d);dot(233,109,4,mint);
        path.reset();path.moveTo(129,71);path.lineTo(173,57);path.lineTo(158,98);path.lineTo(149,82);path.close();
        p.setColor(0xffcdfdf3);c.drawPath(path,p);
        path.reset();path.moveTo(149,82);path.lineTo(173,57);path.lineTo(158,98);path.close();
        p.setColor(mint);c.drawPath(path,p);
        line(264,36,264,48,2,mint);line(258,42,270,42,2,mint);
        c.restore();draw=null;
    }
}
