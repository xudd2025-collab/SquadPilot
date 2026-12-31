package cn.local.squadpilot;

/** Pure visual checks for the gold-miner challenge. Coordinates are in input pixels. */
final class WealthHud {
    final boolean active, reward;
    final int x, y;
    final float scale;
    private static final WealthHud NONE = new WealthHud(false,false,-1,-1,0);

    private WealthHud(boolean active,boolean reward,int x,int y,float scale) {
        this.active=active;
        this.reward=reward;
        this.x=x;
        this.y=y;
        this.scale=scale;
    }

    // Bright stroke / adjacent dark outline pairs relative to each caption center.
    // "掘金贼" moves horizontally as the kill count changes.
    private static final int[] MINER = {
        -24,1,-28,-1,-31,2,-35,7,6,-5,7,-9,0,-9,4,-11,-20,-4,-19,-7,
        -31,-4,-34,-8,0,1,5,-1,32,2,37,5,-5,-5,-7,-9,31,-5,26,-8,
        0,-3,0,-6,-19,2,-14,-3,-24,-4,-28,-8,-16,-8,-12,-8,26,2,23,5,
        0,8,-4,12,-24,-9,-23,-13,-22,9,-20,12,-9,-3,-10,2,-31,-8,-34,-11,
        -20,-9,-15,-13,-5,8,-10,6,18,5,20,10,-17,9,-12,9,21,-6,20,-10
    };
    // "丰饶之间获得奖励" and "点击任意位置关闭界面".
    private static final int[] TITLE = {
        -35,-4,-30,-1,52,4,52,9,9,3,14,4,-45,5,-48,1,3,-7,6,-3,
        56,-8,61,-9,-85,-2,-81,-4,79,-3,84,-7,-57,-3,-52,-5,36,-8,40,-3,
        22,0,19,5,-10,-7,-5,-5,-69,6,-72,4,-19,1,-22,6,-10,5,-14,9,
        34,3,37,7,-68,-5,-73,-5,67,-3,63,-6,-33,8,-33,13,-57,8,-57,13,
        13,-7,17,-3,-45,-5,-43,-1,76,7,71,12,-85,8,-90,8,-22,-9,-26,-7,
        44,-2,40,0,1,9,-2,13,65,7,66,11,43,9,45,13,26,-9,21,-9
    };
    private static final int[] FOOT = {
        -94,-7,-97,-8,100,-3,103,1,-58,7,-53,3,-18,-4,-22,-2,31,-4,31,-8,
        53,-1,49,-4,16,-8,19,-6,88,6,85,2,69,1,73,1,-36,1,-39,-1,
        -49,0,-46,3,-73,0,-76,2,14,5,18,5,37,7,39,4,79,-7,82,-7,
        -7,6,-3,3,-25,8,-30,10,-101,7,-99,9,4,-7,9,-12,-87,7,-87,4,
        -29,-8,-24,-9,-61,-4,-65,-4,25,8,23,4,45,-9,40,-4,59,9,62,4
    };

    static WealthHud inspect(int[] p,int w,int h) {
        if(p==null || w<=h || h<300 || w>p.length/h) return NONE;
        // Try full height and a centered, letterboxed game first. The other scales
        // cover devices with safe-area insets. No action follows a missing cue.
        float fit=Math.min(h/608f,w/1060f);
        for(int k=0;k<=32;k++){
            float s=k==0 ? fit : k==1 ? w/1320f : fit*(1f-(k-1)*.01f);
            if(s>fit+.001f || s<.44f) continue;
            if(label(p,w,h,s,TITLE,-110,5) && label(p,w,h,s,FOOT,271,5)){
                return new WealthHud(false,true,w/2,h/2+Math.round(271*s),s);
            }
            if(!challenge(p,w,h,s) || !label(p,w,h,s,MINER,-162,Math.round(70*s))) continue;
            WealthHud pad=findPad(p,w,h,s);
            if(pad.active) return pad;
        }
        return NONE;
    }

    private static boolean label(int[] p,int w,int h,float s,int[] pairs,int dy,int radius) {
        int cy=h/2+Math.round(dy*s),cx=w/2;
        int[] offset=new int[pairs.length/2];
        for(int i=0;i<pairs.length;i+=2)
            offset[i/2]=Math.round(pairs[i]*s)+w*Math.round(pairs[i+1]*s);
        for(int y=cy-4;y<=cy+4;y++){
            for(int x=cx-radius;x<=cx+radius;x++){
                int base=y*w+x,good=0;
                for(int i=0;i<offset.length;i+=2){
                    int light=p[base+offset[i]],dark=p[base+offset[i+1]];
                    int a=light>>8&255,b=dark>>8&255;
                    if(pairs==MINER){
                        if(a>=148 && (light&255)>135 && a-b>=72) good++;
                    } else if(pairs==TITLE){
                        if((light>>16&255)>=158 && a>=126 && a-(light&255)>45 && b<70) good++;
                    } else if(a>=55 && (light&255)>50 && b<42 && a-b>=30) good++;
                    if(i==10 && good<2) break;
                }
                if(good*10>=pairs.length/4*6) return true;
            }
        }
        return false;
    }

    private static boolean challenge(int[] p,int w,int h,float s) {
        int warm=0,dark=0;
        int y0=h/2-Math.round(283*s);
        for(int dy=-14;dy<=14;dy+=2){
            int base=(y0+Math.round(dy*s))*w+w/2;
            for(int dx=-28;dx<=28;dx+=2){
                int c=p[base+Math.round(dx*s)],r=c>>16&255,g=c>>8&255;
                if(r>=195 && g>=60 && r-(c&255)>95) warm++;
                if(r<100 && g<100) dark++;
            }
        }
        return warm>=59 && dark>=65;
    }

    // Validate the attack icon and three separate skill bezels. Compare rim edges
    // instead of requiring a particular skill image or cooldown color.
    private static final int[] SKILLS={5,-135, -106,-81, -120,38};
    private static int peak(int c) {
        return Math.max(c>>16&255,Math.max(c>>8&255,c&255));
    }

    private static int ringScore(int[] p,int base,int[] skills,int[] rim){
        int score=0;
        for(int d:skills){
            int hits=0;
            for(int i=0;i<rim.length;i+=2){
                int inside=peak(p[base+d+rim[i]]);
                int outside=peak(p[base+d+rim[i+1]]);
                if(outside<120 && inside-outside>52) hits++;
            }
            if(hits<3) return 0;
            score+=hits;
        }
        return score;
    }
    private static WealthHud findPad(int[] p,int w,int h,float s){
        int[] rim=new int[32],small=new int[32],skills=new int[3],icon=new int[81];
        for(int i=0;i<16;i++){
            double angle=i*Math.PI/8;
            for(int j=0;j<2;j++){
                double r=(35+5*j)*s;
                rim[i*2+j]=(int)Math.round(Math.cos(angle)*r)+w*(int)Math.round(Math.sin(angle)*r);
                r=(26+10*j)*s;
                small[i*2+j]=(int)Math.round(Math.cos(angle)*r)+w*(int)Math.round(Math.sin(angle)*r);
            }
        }
        for(int i=0;i<skills.length;i++)
            skills[i]=Math.round(SKILLS[2*i]*s)+w*Math.round(SKILLS[2*i+1]*s);
        for(int i=0;i<icon.length;i++)
            icon[i]=Math.round((i%9-4)*10*s)+w*Math.round((i/9-4)*10*s);
        int best=0,bx=-1,by=-1;
        int startX=Math.max(w*2/3,w-Math.round(300*s)),endX=w-Math.round(66*s);
        int startY=h/2+Math.round(154*s),endY=Math.min(h-Math.round(84*s),h/2+Math.round(230*s));
        for(int y=startY;y<endY;y+=2){
            for(int x=startX;x<endX;x+=2){
                int base=y*w+x,bright=0,dark=0;
                for(int i:icon){
                    int c=p[base+i],r=c>>16&255,g=c>>8&255;
                    if(r>=199 && g>112 && r-(c&255)>52) bright++;
                    if(g<80) dark++;
                }
                if(bright<12 || dark<14) continue;
                int score=Math.max(ringScore(p,base,skills,rim),ringScore(p,base,skills,small));
                if(score>best){best=score;bx=x;by=y;}
            }
        }
        return best>=19 ? new WealthHud(true,false,bx,by,s) : NONE;
    }
}
