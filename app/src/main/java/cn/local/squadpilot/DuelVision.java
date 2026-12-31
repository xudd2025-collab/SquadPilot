package cn.local.squadpilot;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;

/** Game settings, Ninja Battle and settlement. Search anchors, never tap a fallback location. */
final class DuelVision {
    enum Kind { NONE, GEAR, TAB, LIST, CHECKED, EMPTY, UNKNOWN_BOX, NINJA, START, RESULT }
    static final class Scene {
        final Kind kind;
        final int x,y;
        final float scale;
        // A section landmark guides scrolling only. It never authorizes a tap.
        final int sectionY;
        private final byte[] content;
        Scene(Kind kind,int x,int y,float s){this(kind,x,y,s,-1,null);}
        Scene(Kind kind,int x,int y,float s,int sectionY,byte[] content){
            this.kind=kind;this.x=x;this.y=y;scale=s;
            this.sectionY=sectionY;this.content=content;
        }
        boolean sameList(Scene other){
            if(other==null||content==null||other.content==null||content.length!=other.content.length)return false;
            int changes=0;
            for(int i=0;i<content.length;i++)
                if(Math.abs((content[i]&255)-(other.content[i]&255))>26)changes++;
            return changes*100<=content.length*3;
        }
        @Override public String toString(){return kind+" "+x+","+y+" @"+scale;}
    }
    static final Scene NONE=new Scene(Kind.NONE,0,0,0);
    private static final class Model {
        final int channel;
        final int[] data;
        Model(String[] row){
            channel=8*"bgr".indexOf(row[1]);
            data=new int[row.length-2];
            for(int i=0;i<data.length;i++)data[i]=Integer.parseInt(row[i+2]);
        }
    }
    private final HashMap<String,Model> models=new HashMap<>();
    DuelVision(InputStream stream)throws IOException{
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(stream,StandardCharsets.US_ASCII))){
            String line;
            while((line=reader.readLine())!=null){
                String[] parts=line.split(",");
                models.put(parts[0],new Model(parts));
            }
        }
    }
    private static final class Hit {
        int x,y,score;
        boolean duplicate;
    }
    private final class Frame {
        final int[] p;
        final int w,h;
        final float fit;
        Frame(int[] p,int w,int h){this.p=p;this.w=w;this.h=h;fit=Math.min(h/608f,w/1060f);}
        int x(int ref,float s){return Math.round(w*.5f+(ref-660)*s);}
        int y(int ref,float s){return Math.round(h*.5f+(ref-304)*s);}
        Hit find(String name,float s,int cx,int cy,int rx,int ry,int threshold){
            Model model=models.get(name);
            int[] d=model.data,off=new int[d.length/2];
            int mx=0,my=0;
            for(int i=0;i<off.length;i++){
                int a=Math.round(d[2*i]*s*.5f),b=Math.round(d[2*i+1]*s*.5f);
                off[i]=a+w*b;mx=Math.max(mx,Math.abs(a));my=Math.max(my,Math.abs(b));
            }
            Hit hit=null;
            int n=off.length/2;
            for(int j=Math.max(my,cy-ry);j<=Math.min(cy+ry,h-my-1);j++){
                for(int i=Math.max(mx,cx-rx);i<=Math.min(cx+rx,w-mx-1);i++){
                    int at=j*w+i,score=0,count=0;
                    for(int k=0;k<off.length;k+=2){
                        int a=(p[at+off[k]]>>model.channel)&255,b=(p[at+off[k+1]]>>model.channel)&255;
                        if(a>=132&&b<=128&&a-b>=56)count++;
                        score+=a-b;
                        if(k==14&&count<4)break;
                    }
                    if(count*100<n*threshold||score<n*88)continue;
                    if(hit==null)hit=new Hit();
                    else if(Math.abs(j-hit.y)>15*s||Math.abs(i-hit.x)>15*s)hit.duplicate=true;
                    if(score>hit.score){hit.x=i;hit.y=j;hit.score=score;}
                }
            }
            return hit;
        }
        Hit at(String name,float s,int x,int y,int radius){
            return find(name,s,x(x,s),y(y,s),radius,radius,66);
        }
        // Read the inside AND outside of the checkbox. Missing green alone
        // cannot mean OFF. Match a neutral brown fill enclosed by a lighter rim.
        Kind checkbox(int cx,int cy,float s){
            if(cx<20*s||cx>=w-20*s||cy<20*s||cy>=h-20*s)return Kind.UNKNOWN_BOX;
            int green=0,brown=0,edge=0;
            for(int j=-10;j<=10;j+=2)for(int i=-10;i<=10;i+=2){
                int c=p[(cy+Math.round(j*s))*w+cx+Math.round(i*s)];
                int r=c>>16&255,g=c>>8&255,b=c&255;
                if(g>159&&g-r>37&&g-b>17)green++;
                if(g>=72&&g<111&&r>=g&&r-g<20&&g-b>=8&&g-b<=28)brown++;
            }
            for(int k=-8;k<=8;k+=2)for(int side:new int[]{-1,1}){
                int a=p[(cy+Math.round(k*s))*w+cx+Math.round(side*18*s)];
                int b=p[(cy+Math.round(side*18*s))*w+cx+Math.round(k*s)];
                if((a>>8&255)>=113&&(a>>8&255)<169)edge++;
                if((b>>8&255)>=113&&(b>>8&255)<169)edge++;
            }
            if(edge<23)return Kind.UNKNOWN_BOX;
            if(green>=17)return Kind.CHECKED;
            return green==0&&brown>=107?Kind.EMPTY:Kind.UNKNOWN_BOX;
        }
        Scene list(float s){
            // Compare only the scrollable area. Ignore the fixed header,
            // navigation rail, assistant overlay and animated village.
            byte[] content=new byte[32*24];
            for(int j=0;j<24;j++){
                int row=y(161+15*j,s)*w;
                for(int i=0;i<32;i++)content[32*j+i]=(byte)(p[row+x(423+20*i,s)]>>8);
            }
            Hit pve=find("pve",s,x(812,s),y(335,s),6,Math.round(181*s),70);
            // The gutter avoids checkboxes and the network settings link.
            return new Scene(Kind.LIST,x(725,s),y(478,s),s,
                    pve!=null&&!pve.duplicate?pve.y:-1,content);
        }
        Scene settings(float s){
            Hit close=at("close",s,1040,92,6);
            if(close==null||at("title",s,369,88,7)==null)return NONE;
            Hit tab=find("tab",s,x(319,s),y(305,s),6,Math.round(24*s),61);
            if(tab==null)return NONE;
            int shade=(p[y(283,s)*w+x(260,s)]>>8)&255;
            if(shade>=221&&at("functions",s,507,247,6)!=null)
                return new Scene(Kind.TAB,tab.x,tab.y,s);
            if(shade<186||shade>216)return NONE;
            Hit option=find("option",s,x(816,s),y(335,s),5,Math.round(181*s),70);
            if(option==null)return list(s);
            if(!option.duplicate&&option.y>y(509,s))return list(s);
            int bx=option.x+Math.round(190*s),by=option.y+Math.round(s);
            Kind reading=option.duplicate?Kind.UNKNOWN_BOX:checkbox(bx,by,s);
            if(reading==Kind.EMPTY)return new Scene(reading,close.x,close.y,s);
            return new Scene(reading,bx,by,s);
        }
        Scene examine(boolean setup,boolean battle,boolean village){
            // Full-height and centered letterbox first, then nearby UI scales.
            for(int k=0;k<=35;k++){
                float s=k==0?fit:k==1?w/1320f:fit*(1-(k-1)*.01f);
                if(s>fit+.002f||s<.44f)continue;
                if(battle){
                    if(at("damage",s,247,412,8)!=null&&at("combo",s,350,413,8)!=null)
                        return new Scene(Kind.RESULT,0,0,s);
                }else if(setup){
                    Scene settings=settings(s);
                    if(settings!=NONE)return settings;
                    if(village){
                        Hit gear=find("gear",s,Math.round(w*.087f),y(128,s),w/14,Math.round(18*s),76);
                        if(gear!=null&&!gear.duplicate)return new Scene(Kind.GEAR,gear.x,gear.y,s);
                    }
                }else{
                    Hit ninja=at("ninja",s,386,535,7);
                    if(ninja!=null&&at("rank",s,584,535,7)!=null)
                        return new Scene(Kind.NINJA,ninja.x,ninja.y,s);
                    Hit solo=at("solo",s,166,188,8);
                    if(solo==null||at("team",s,166,416,8)==null)continue;
                    // Only the highlighted red single-player tab authorizes a start.
                    int red=0;
                    for(int j=-55;j<=55;j+=5){
                        int c=p[(solo.y+Math.round(j*s))*w+solo.x+Math.round(29*s)];
                        if((c>>16&255)>100&&(c>>16&255)-(c>>8&255)>65)red++;
                    }
                    if(red<15)continue;
                    Hit fight=find("fight",s,w-Math.round(87*s),y(514,s),
                            Math.round(115*s),Math.round(24*s),70);
                    if(fight!=null&&!fight.duplicate)return new Scene(Kind.START,fight.x,fight.y,s);
                }
            }
            return NONE;
        }
    }
    Scene inspect(int[] p,int w,int h,boolean setup,boolean battle,boolean village){
        if(p==null||w<=h||h<300||w>p.length/h)return NONE;
        return new Frame(p,w,h).examine(setup,battle,village);
    }
    // Practice is explicitly selected. Both top toolbar buttons must remain visible.
    boolean practice(int[] p,int w,int h){
        if(p==null||w<=h||h<300||w>p.length/h)return false;
        Frame f=new Frame(p,w,h);
        for(int k=0;k<=35;k++){
            float s=k==0?f.fit:k==1?w/1320f:f.fit*(1-(k-1)*.01f);
            if(s>f.fit+.002f||s<.44f)continue;
            if(f.find("reset",s,f.x(557,s),f.y(31,s),6,6,56)!=null
                    &&f.find("layout",s,f.x(695,s),f.y(30,s),6,6,56)!=null)return true;
        }
        return false;
    }
}
