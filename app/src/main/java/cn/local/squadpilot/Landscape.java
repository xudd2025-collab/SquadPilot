package cn.local.squadpilot;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.Random;

/** A scalable ink landscape for the dashboard. Coordinates are in a 360 x 142 view box. */
final class Landscape extends View {
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF bounds = new RectF();
    private final LinearGradient sky=new LinearGradient(0,0,355,80,0xfff1e9d8,0xfff8d5ab,Shader.TileMode.CLAMP);
    private final LinearGradient haze=new LinearGradient(20,0,236,0,0xfff1e9d8,0x00f1e9d8,Shader.TileMode.CLAMP);
    private final Random random = new Random();
    private static final int DARK=0xff293138, ROOF=0xff384044, LIGHT=0xfff9dfad;
    Landscape(Context context){super(context);}
    private void polygon(Canvas canvas,int color,float... xy){
        ink.setColor(color);path.reset();path.moveTo(xy[0],xy[1]);
        for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);
        path.close();canvas.drawPath(path,ink);
    }
    private void ridge(Canvas c,int color,float... xy){
        path.reset();path.moveTo(0,142);path.lineTo(xy[0],xy[1]);
        for(int i=2;i<xy.length;i+=2){
            float x0=xy[i-2],y0=xy[i-1],x1=xy[i],y1=xy[i+1];
            for(float x=x0+2;x<x1;x+=2)
                path.lineTo(x,y0+(y1-y0)*(x-x0)/(x1-x0)+random.nextFloat()*2.4f);
            path.lineTo(x1,y1);
        }
        path.lineTo(360,142);path.close();ink.setColor(color);c.drawPath(path,ink);
    }
    private void pine(Canvas c,float x,float y,float h){
        ink.setColor(DARK);
        c.drawRect(x-h*.025f,y-h,x+h*.025f,y,ink);
        for(int i=0;i<6;i++){
            float b=y-h*(.75f-i*.12f),w=h*(.07f+i*.022f);
            polygon(c,DARK,x,b-h*.26f,x-w,b+1,x-1,b-1,x+w,b);
        }
    }
    private void pagoda(Canvas c){
        c.save();c.translate(286,46);
        polygon(c,DARK,-.8f,5,0,-18,1,4);
        for(int i=0;i<4;i++)c.drawCircle(0,-2-i*2.3f,2-i*.27f,ink);
        for(int i=0;i<5;i++){
            float w=14+i*2.6f;
            ink.setColor(0xff754235);c.drawRect(-w*.52f,7,w*.52f,17,ink);
            ink.setColor(LIGHT);
            for(int j=-2;j<=2;j++)c.drawRect(j*w*.17f-1.1f,10,j*w*.17f+1.1f,14,ink);
            polygon(c,DARK,-w,6,-w*.75f,7,-5,1,0,-3,5,1,w*.75f,7,w,6,w*.83f,9,
                    w*.5f,10,-w*.5f,10,-w*.83f,9);
            polygon(c,ROOF,-w,6,0,-2,w,6,0,5);
            ink.setColor(DARK);c.drawRect(-w*.67f,14,w*.67f,15.5f,ink);
            c.translate(0,12);
        }
        c.restore();
    }
    @Override protected void onDraw(Canvas c){
        int w=getWidth(),h=getHeight();random.setSeed(31);
        c.save(); bounds.set(0,0,w,h);path.reset();path.addRoundRect(bounds,Ui.dp(getContext(),18),Ui.dp(getContext(),18),Path.Direction.CW);c.clipPath(path);
        c.scale(w/360f,h/142f);
        ink.setShader(sky);
        c.drawRect(0,0,360,142,ink);ink.setShader(null);
        ink.setColor(0xffea623d);c.drawCircle(254,55,37,ink);
        for(int i=0;i<13;i++){
            float x=155+random.nextFloat()*200,y=28+random.nextFloat()*54;
            ink.setColor(0x73fff1da);c.drawOval(x-26,y,x+29,y+1.6f,ink);
        }
        ridge(c,0xffdfb896,0,115,118,99,137,86,148,91,180,67,190,74,204,65,236,89,269,69,317,79,359,46);
        ridge(c,0xffb39881,0,132,125,109,161,101,191,85,202,89,214,81,243,97,300,85,320,61,341,67,360,53);
        ridge(c,0xff807975,0,138,128,121,183,101,199,104,223,97,243,106,266,98,303,101,344,74,360,70);
        ink.setShader(haze);
        c.drawRect(0,0,238,142,ink); ink.setShader(null);
        pagoda(c);
        for(int i=0;i<7;i++){
            float x=175+random.nextFloat()*53,y=22+random.nextFloat()*27,s=2+random.nextFloat()*3;
            polygon(c,ROOF,x-s,y-2,x,y-.3f,x+s,y-3,x,y+1);
        }
        ridge(c,0xff45494a,92,142,202,123,250,112,272,105,299,104,326,112,360,91);
        for(int i=0;i<23;i++){
            float x=223+random.nextFloat()*145;
            if(x<266||x>307)pine(c,x,129-(x-223)*.15f,9+random.nextFloat()*23);
        }
        ridge(c,DARK,149,142,204,136,225,130,256,127,267,118,307,115,342,101,360,99);
        pine(c,346,106,52);pine(c,334,109,40);pine(c,359,110,70);
        c.restore();
    }
}
