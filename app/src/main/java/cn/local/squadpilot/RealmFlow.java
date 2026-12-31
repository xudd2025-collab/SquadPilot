package cn.local.squadpilot;

import static cn.local.squadpilot.RealmSigns.*;

final class RealmFlow {
    enum State { UNKNOWN, STREET, SYSTEM_MATCH, REMATCH, FULL, WAIT, READY, START, BATTLE, CARDS, PRIZE }
    record Frame(State state,int x,int y,int vx,int vy,float sx,float sy,int arrow){
        Frame(State state,int x,int y,int vx,int vy,float sx,float sy){
            this(state,x,y,vx,vy,sx,sy,0);
        }
    }
    enum Mode { SEARCH, CHASE, CLOSE }
    enum Key {
        ULTIMATE(2354,728), FIRST(2105,1080), SECOND(2132,841), PUNCH(2337,995);
        final int x,y;
        Key(int x,int y){this.x=x;this.y=y;}
    }
    record Move(Mode mode,double x,double y){
        Key[] attacks(){
            if(mode!=Mode.CLOSE)return new Key[0];
            return new Key[]{Key.ULTIMATE,Key.FIRST,Key.SECOND,Key.PUNCH,Key.PUNCH};
        }
    }
    private static final int NEAR_X=275,NEAR_Y=140;
    private long searchStart=-1;
    private int heading=1;
    Move move(Frame f,long now){
        if(f.state!=State.BATTLE)throw new IllegalArgumentException();
        if(f.x>0&&f.y>0){
            searchStart=-1;
            double x=f.vx/f.sx,y=f.vy/f.sy;
            if(Math.abs(x)>30)heading=x<0?-1:1;
            // Feet must be close on both axes. A missing target never passes this test.
            if(Math.abs(x)<=NEAR_X&&Math.abs(y)<=NEAR_Y)return new Move(Mode.CLOSE,0,0);
            // Ease off at the edge of the attack zone without lifting the finger.
            double remaining=Math.max(Math.abs(x)-NEAR_X,2*(Math.abs(y)-NEAR_Y));
            if(Math.abs(x)<115)x=0;
            if(Math.abs(y)>78)y*=1.65;
            else y=0;
            double length=Math.hypot(x,y);
            double deflection=Math.min(1,.44+remaining/510);
            return new Move(Mode.CHASE,deflection*x/length,deflection*y/length);
        }
        if(f.arrow!=0){
            heading=f.arrow;
            searchStart=now;
            return new Move(Mode.SEARCH,heading,0);
        }
        if(searchStart<0)searchStart=now;
        // Sweep across the arena, changing lanes at the ends.
        long t=(now-searchStart)%6800;
        double side=t<3400?heading:-heading;
        double vertical=t%3400<2450?0:(t<3400?-.72:.72);
        double length=Math.hypot(side,vertical);
        return new Move(Mode.SEARCH,side/length,vertical/length);
    }
    static final Frame NONE=new Frame(State.UNKNOWN,0,0,0,0,0,0);
    boolean entered,playing;
    boolean settling,returned,sawPrize;
    private long settlementStarted;
    private Frame previous=NONE;
    private long lastTap=-10000,lostAt;
    boolean act(Frame f,long now){
        Frame old=previous;
        previous=f;
        if(f.state!=State.UNKNOWN)entered=true;
        // The game awards the free flips on countdown expiry. Never touch a card.
        if(f.state==State.CARDS||f.state==State.PRIZE){
            if(!settling)settlementStarted=now;
            settling=true;
            playing=true;
            if(f.state==State.PRIZE&&old.state==State.PRIZE){
                sawPrize=true;
                if(now-lastTap>=2600){lastTap=now;return true;}
            }
            return false;
        }
        if(settling){
            if(f.state==old.state&&(f.state==State.REMATCH||f.state==State.FULL||f.state==State.WAIT||
                    f.state==State.START||f.state==State.SYSTEM_MATCH))returned=true;
            return false;
        }
        if(f.state==State.BATTLE){playing=true;lostAt=0;return false;}
        if(playing){
            if(lostAt==0)lostAt=now;
            return false;
        }
        if(f.state==State.FULL||f.state==State.WAIT||f.state==State.UNKNOWN||f.state!=old.state||
                Math.abs(f.x-old.x)>12||Math.abs(f.y-old.y)>12)return false;
        if(now-lastTap<(f.state==State.START?950:f.state==State.REMATCH?6000:2300))return false;
        lastTap=now;
        return true;
    }
    boolean ended(long now){return settling?now-settlementStarted>90000:playing&&lostAt!=0&&now-lostAt>45000;}
    static GlyphFinder.Result village(GlyphFinder finder,int[] p,int w,int h){
        GlyphFinder.Result r=finder.find(p,w,h);
        int nh=Math.round(w*1216f/2640);
        if(r.challengeAmbiguous||(r.village()&&r.challenge!=null)||Math.abs(nh-h)<8)return r;
        int[] q=new int[w*nh];
        for(int y=0;y<nh;y++)System.arraycopy(p,(int)((y+.5)*h/nh)*w,q,y*w,w);
        var a=finder.find(q,w,nh);
        var t=a.challenge;
        if(!a.village())return r;
        if(t==null)return r.village()?r:a;
        a.challenge=new GlyphFinder.Hit(t.x,t.y*h/nh,t.w,t.h*h/nh,t.score);
        return a;
    }
    // At the left scroll limit the player sprite covers the challenge label.
    // Shift the scenery, never tap the estimated position behind the sprite.
    static boolean shiftRight(GlyphFinder.Result r,int width){
        return r.village()&&r.challenge==null&&r.raid!=null&&r.raid.x<width*.71f;
    }
    static Frame inspect(int[] p,int w,int h,boolean street){
        for(float k:new float[]{0,h/1216f,w/2640f}){
            float sx=k==0?w/2640f:k,sy=k==0?h/1216f:k;
            View v=new View(p,w,h,sx,sy);
            if(v.has(COUNTDOWN)&&v.has(FLIP_NOTE))return v.frame(State.CARDS,0,0);
            if(v.has(PRIZE_LEFT)&&v.has(PRIZE_RIGHT))return v.frame(State.PRIZE,1315,955);
            if(v.has(DAMAGE)&&v.has(PAUSE)&&v.has(PUNCH))return v.battle();
            if(v.has(SYSTEM)&&v.has(ROOM))return v.frame(State.SYSTEM_MATCH,1458,895);
            if(v.has(TICKET)&&v.has(RULE)){
                return v.room();
            }
        }
        if(street){
            for(float sx:new float[]{h/1216f,w/2640f}){
                View v=new View(p,w,h,sx,h/1216f);
                int best=0,bx=0,by=0;
                for(int y=h*27/100;y<h*35/100;y++)for(int x=(int)(27*sx);x<w-27*sx;x++){
                    int n=v.score(SIGN,x-Math.round(249*sx),y-Math.round(374*v.sy));
                    if(n>best){best=n;bx=x;by=y;}
                }
                if(best>=52)return new Frame(State.STREET,bx,by,0,0,sx,v.sy);
            }
        }
        return NONE;
    }
    record View(int[] p,int w,int h,float sx,float sy){
        Frame frame(State s,int x,int y){
            return new Frame(s,Math.round(w/2f+(x-1320)*sx),Math.round(h/2f+(y-608)*sy),0,0,sx,sy);
        }
        // The three columns are 455 reference pixels apart. A two-person
        // room uses the two half-step positions. Solo and middle captain overlap.
        boolean shifted(int[] pattern,int offset){
            int x=Math.round(w/2f+(offset-1320)*sx),y=Math.round(h/2f-608*sy);
            for(int i=-2;i<=2;i++)for(int j=-1;j<=1;j++)
                if(score(pattern,x+i,y+j)>=52)return true;
            return false;
        }
        boolean ready(int slot){
            return shifted(BADGE,(slot-1)*455)||shifted(BADGE2,(slot-2)*455);
        }
        Frame room(){
            if(!has(FIGHT))return frame(State.WAIT,0,0);
            boolean left=shifted(CAP,0),middle=shifted(CAP,455),right=shifted(CAP,910);
            boolean a=ready(0),b=ready(1),c=ready(2);
            boolean peerLeft=shifted(LOOK,-455),peerRight=shifted(LOOK,455);
            if(left||right||a||c||peerLeft||peerRight){
                boolean all=(left&&b&&c)||(middle&&a&&c)||(right&&a&&b);
                if(all&&(left?1:0)+(middle?1:0)+(right?1:0)==1)
                    return frame(State.START,2480,1050);
                return frame(State.FULL,0,0);
            }
            if(has(CANCEL)||has(SEARCHING))return frame(State.WAIT,0,0);
            boolean shortTeam=middle||shifted(CAP,227)||shifted(CAP,683);
            if(shortTeam&&has(MATCH)&&!b&&!shifted(LOOK,0))return frame(State.REMATCH,1522,1110);
            return frame(State.WAIT,0,0);
        }
        boolean has(int[] a){return score(a,Math.round(w/2f-1320*sx),Math.round(h/2f-608*sy))>=51;}
        int score(int[] a,int ox,int oy){
            int hits=0;
            for(int i=0;i<a.length;i+=2){
                int x=ox+(int)(a[i]*sx),y=oy+(int)(a[i+1]*sy);
                if(x<0||x>=w||y<0||y>=h)return 0;
                int g=p[y*w+x]>>8&255;
                if((i%4==0)?g>125:g<105)hits++;
                if(i==30&&hits<10)return 0;
            }
            return hits;
        }
        // Off-screen arrows point out of the play area. They can only guide
        // search, never enable attacks. Check both the wedge and its outline.
        boolean orange(int x,int y){
            if(x<0||x>=w||y<0||y>=h)return false;
            int c=p[y*w+x],r=c>>16&255,g=c>>8&255,b=c&255;
            return r>155&&r-g>62&&g-b>24&&b<105;
        }
        boolean arrowAt(int side){
            int base=Math.round(w/2f+(side<0?-970:819)*sx);
            for(int x=base-3;x<=base+3;x++)
            for(int y=(int)(h*.49);y<=h*.525;y++){
                int inside=0,empty=0;
                for(int j=-24;j<=24;j+=6){
                    int row=y+Math.round(j*sy);
                    for(int i=-12;i<=12;i+=6){
                        if(orange(x+Math.round(side*(i-Math.abs(j)*.6f)*sx),row))inside++;
                        if(!orange(x+Math.round(side*(i+46)*sx),row))empty++;
                        if(!orange(x+Math.round(side*(i-50)*sx),row))empty++;
                    }
                }
                if(inside>=36&&empty>=67)return true;
            }
            return false;
        }
        // Locate the cyan player ellipse and the warm core with red flanks at enemy feet.
        Frame battle(){
            boolean left=arrowAt(-1),right=arrowAt(1);
            if(left!=right)return new Frame(State.BATTLE,0,0,0,0,sx,sy,left?-1:1);
            int self=0,enemy=0,px=0,py=0,tx=0,ty=0;
            int step=Math.max(2,Math.round(6*sx));
            // Vote for an elliptical cyan ring, not the blue pickup and skill icons.
            int[] votes=new int[w*h];
            // Keep the best red marker per small region until we know where the
            // player is. A distant, brighter marker must not mask a nearby enemy.
            int cell=Math.max(12,Math.round(105*sx)),cols=(w+cell-1)/cell;
            int[] markers=new int[cols*((h+cell-1)/cell)],strength=new int[markers.length];
            int[] offsets=new int[32];
            for(int i=0;i<32;i++){
                double t=i*Math.PI/16;
                offsets[i]=(int)Math.round(97*sx*Math.cos(t))+(int)Math.round(34*sy*Math.sin(t))*w;
            }
            for(int y=h*44/100;y<h*96/100;y+=2)for(int x=w/30;x<w*97/100;x+=2){
                if((x<w*.2&&y<h*.53)||(x>w*.67&&y>h*.83&&x<w*.86))continue;
                int c=p[y*w+x],r=c>>16&255,g=c>>8&255,b=c&255;
                if(!(x>w*.53&&x<w*.61&&y>h*.79)&&b>142&&g>105&&b-r>65&&g-r>43&&b-g<32){
                    for(int off:offsets){
                        int pos=y*w+x-off;
                        if(pos>=0&&pos<p.length)votes[pos]++;
                    }
                }
                if(r<=225||g<=125||r-b<=100||y>h*.906&&x>w*.20&&x<w*.60)continue;
                if((x>w*.76&&x<w*.95&&y>h*.72)||x>w*.84&&x<w*.94&&y>h*.52&&y<h*.69)continue;
                int n=0,red=0;
                for(int j=-5;j<=5;j++)for(int i=-14;i<=14;i++){
                    int xx=x+i*step,yy=y+j*step;
                    if(xx<0||xx>=w||yy<0||yy>=h)continue;
                    int z=p[yy*w+xx],u=z>>16&255,v=z>>8&255,t=z&255;
                    if(Math.abs(i)>7){
                        if(u>155&&u-v>80&&v<130){red++;n++;}
                    }else if(u>225&&v>120&&u-t>95)n++;
                }
                int slot=y/cell*cols+x/cell;
                if(red>=16&&n>=65&&n>strength[slot]){
                    strength[slot]=n;
                    markers[slot]=y*w+x;
                }
            }
            for(int y=h*46/100;y<h*94/100;y+=3)for(int x=w/20;x<w*95/100;x+=3){
                if(x>w*.72&&x<w*.93&&y>h*.59)continue;
                int total=0;
                for(int j=y-4;j<=y+4;j++)for(int i=x-4;i<=x+4;i++)total+=votes[j*w+i];
                if(total>self){self=total;px=x;py=y;}
            }
            double best=Double.NEGATIVE_INFINITY;
            for(int i=0;i<markers.length;i++){
                if(markers[i]==0)continue;
                int x=markers[i]%w,y=markers[i]/w;
                double value=strength[i]-.12*Math.hypot((x-px)/sx,2*(y-py)/sy);
                if(value>best){best=value;enemy=strength[i];tx=x;ty=y;}
            }
            // Refine ring centers instead of steering towards a bright rim pixel.
            if(self<28||enemy<65)return new Frame(State.BATTLE,0,0,0,0,sx,sy);
            {
                int ox=tx,oy=ty,count=0,sumX=0,sumY=0;
                for(int y=Math.max(0,oy-7*step);y<Math.min(h,oy+7*step);y+=2)
                    for(int x=Math.max(0,ox-20*step);x<Math.min(w,ox+20*step);x+=2){
                        int z=p[y*w+x],r=z>>16&255,g=z>>8&255,b=z&255;
                        if(r>225&&g>120&&r-b>95){
                            count++;sumX+=x;sumY+=y;
                        }
                    }
                if(count>0){
                    
                    tx=sumX/count;ty=sumY/count;
                }
            }
            return new Frame(State.BATTLE,px,py,tx-px,ty-py,sx,sy);
        }
    }
    void interrupted(){previous=NONE;}
}





