package cn.local.squadpilot;

import static cn.local.squadpilot.RealmSigns.*;

final class RealmFlow {
    enum State { UNKNOWN, STREET, SYSTEM_MATCH, REMATCH, FULL, WAIT, READY, START, BATTLE, FAILED, CARDS, PRIZE }
    static final int SECOND_HOLD_MS=7000;
    record Sight(int selfX,int selfY,int enemyX,int enemyY){}
    record Frame(State state,int x,int y,int vx,int vy,float sx,float sy,int arrow,int flame,int buttons,Sight sight,int hp){
        Frame(State state,int x,int y,int vx,int vy,float sx,float sy,int arrow,int flame,int buttons,Sight sight){
            this(state,x,y,vx,vy,sx,sy,arrow,flame,buttons,sight,-1);
        }
        Frame(State state,int x,int y,int vx,int vy,float sx,float sy,int arrow,int flame,int buttons){
            this(state,x,y,vx,vy,sx,sy,arrow,flame,buttons,null);
        }
        Frame(State state,int x,int y,int vx,int vy,float sx,float sy,int arrow,int flame){
            this(state,x,y,vx,vy,sx,sy,arrow,flame,0);
        }
        Frame(State state,int x,int y,int vx,int vy,float sx,float sy,int arrow){
            this(state,x,y,vx,vy,sx,sy,arrow,0);
        }
        Frame(State state,int x,int y,int vx,int vy,float sx,float sy){
            this(state,x,y,vx,vy,sx,sy,0);
        }
    }
    enum Mode { SEARCH, CHASE, CLOSE, BLACK, WHITE, SEAL, STAND }
    enum Key {
        ULTIMATE(2354,728), FIRST(2105,1080), SECOND(2132,841), PUNCH(2337,995);
        final int x,y;
        Key(int x,int y){this.x=x;this.y=y;}
    }
    record Move(Mode mode,double x,double y,Key key,int duration){
        Move(Mode mode,double x,double y){this(mode,x,y,null,0);}
        Key[] attacks(){return key==null?new Key[0]:new Key[]{key};}
    }
    static final int PAIN=8,SUB_READY=32;
    private int lastHp=-1;
    private long hpAt,subAfter;
    boolean substitute(Frame f,long now){
        if(f.state!=State.BATTLE){
            if(f.state!=State.UNKNOWN){lastHp=-1;subAfter=0;}
            return false;
        }
        if(f.hp<0)return false;
        boolean hit=lastHp-f.hp>=3&&now-hpAt<=1250;
        lastHp=f.hp;
        hpAt=now;
        if(!hit||now<subAfter||(f.buttons&SUB_READY)==0)return false;
        subAfter=now+1350;
        punchNext=false;
        return true;
    }
    private final long[] retryAfter=new long[3];
    private long painUntil;
    private boolean punchNext;
    private Move attack(Frame f,long now){
        if(!punchNext){
            for(Key key:now<painUntil?new Key[]{Key.SECOND,Key.FIRST}:new Key[]{Key.FIRST,Key.SECOND}){
                int i=key.ordinal();
                if((f.buttons&(1<<i))==0||now<retryAfter[i])continue;
                retryAfter[i]=now+3200;
                punchNext=true;
                int duration=100;
                if(now<painUntil)duration=key==Key.SECOND?SECOND_HOLD_MS:850;
                return new Move(Mode.CLOSE,0,0,key,duration);
            }
        }
        punchNext=false;
        return new Move(Mode.CLOSE,0,0,Key.PUNCH,1450);
    }
    private static final int NEAR_X=385,NEAR_Y=140;
    private long searchStart=-1;
    private int heading=1;
    private int flame;
    private long runUntil;
    static final int SEAL=16;
    private long standingUntil;
    private int sealHeading=1;
    private Move approachSeal(Frame f,long now){
        if(now<standingUntil)return new Move(Mode.STAND,0,0);
        Sight v=f.sight;
        boolean visible=v!=null&&v.enemyX>0;
        double px=v!=null&&v.selfX>0?v.selfX/f.sx:1320;
        double py=v!=null&&v.selfY>0?v.selfY/f.sy:740;
        if(visible){
            double dx=v.enemyX/f.sx-px,dy=v.enemyY/f.sy-py;
            if(Math.abs(dx)<94&&Math.abs(dy)<58&&v.selfX>0){
                standingUntil=now+1150;
                return new Move(Mode.STAND,0,0);
            }
            if(Math.abs(dx)>70)sealHeading=dx<0?-1:1;
            if(Math.abs(dx)<65)dx=0;
            if(Math.abs(dy)<38)dy=0;
            double len=Math.hypot(dx,dy*1.65);
            if(len<1)return new Move(Mode.STAND,0,0);
            double speed=Math.min(.87,.34+len/1100);
            return new Move(Mode.SEAL,speed*dx/len,speed*dy*1.65/len);
        }
        if(px<380)sealHeading=1;
        if(px>2260)sealHeading=-1;
        double y=Math.abs(740-py)<60?0:Math.copySign(.62,740-py);
        return new Move(Mode.SEAL,.76*sealHeading,y);
    }
    private long selfAt=-10000,enemyAt=-10000;
    private double selfX,selfY,enemyX,enemyY;
    void observe(Frame f,long now){
        if(f.state!=State.BATTLE)return;
        if((f.buttons&PAIN)!=0)painUntil=now+5000;
        Sight seen=f.sight;
        if(seen==null&&f.x>0)seen=new Sight(f.x,f.y,f.x+f.vx,f.y+f.vy);
        if(seen==null)return;
        if(seen.selfX>0){selfAt=now;selfX=seen.selfX/f.sx;selfY=seen.selfY/f.sy;}
        if(seen.enemyX>0){enemyAt=now;enemyX=seen.enemyX/f.sx;enemyY=seen.enemyY/f.sy;}
    }
    Move move(Frame f,long now){
        if(f.state!=State.BATTLE)throw new IllegalArgumentException();
        if((f.buttons&SEAL)!=0)return approachSeal(f,now);
        standingUntil=0;
        observe(f,now);
        if(f.flame!=0&&flame!=f.flame){
            flame=f.flame;
            runUntil=now+1850;
            searchStart=-1;
        }
        if(now<runUntil&&flame!=0)return new Move(flame<0?Mode.BLACK:Mode.WHITE,flame,0);
        if(f.x>0&&f.y>0){
            searchStart=-1;
            double x=f.vx/f.sx,y=f.vy/f.sy;
            if(Math.abs(x)>30)heading=x<0?-1:1;
            // Ready ultimates take priority even when a follow-up punch is queued.
            int ult=Key.ULTIMATE.ordinal();
            if((f.buttons&(1<<ult))!=0&&now>=retryAfter[ult]&&Math.abs(x)<=540&&Math.abs(y)<=170){
                retryAfter[ult]=now+1250;
                punchNext=false;
                return new Move(Mode.CLOSE,0,0,Key.ULTIMATE,115);
            }
            // Feet must be close on both axes. A missing target never passes this test.
            if(Math.abs(x)<=NEAR_X&&Math.abs(y)<=NEAR_Y)return attack(f,now);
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
        // A partially hidden pair can guide movement, never start a skill.
        if(now-enemyAt<950&&now-selfAt<950){
            double dx=enemyX-selfX,dy=enemyY-selfY;
            double length=Math.hypot(dx,dy);
            if(length>80)return new Move(Mode.SEARCH,.65*dx/length,.65*dy/length);
        }
        if(now==enemyAt&&Math.abs(enemyX-1320)>180)heading=enemyX<1320?-1:1;
        if(searchStart<0)searchStart=now;
        // Sweep across the arena, changing lanes at the ends.
        long t=(now-searchStart)%6800;
        double side=t<3400?heading:-heading;
        if(now==selfAt&&((selfX<310&&side<0)||(selfX>2330&&side>0))){
            heading=side<0?1:-1;
            searchStart=now;
            return new Move(Mode.SEARCH,heading,0);
        }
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
    private boolean retry;
    private long unknownSince=-1;
    private boolean inTeam;
    boolean loadingTeam(){return inTeam&&unknownSince>=0;}
    long waitingSeconds(long now){return unknownSince<0?0:(now-unknownSince)/1000;}
    boolean waitExpired(long now){return waitingSeconds(now)>=(inTeam?300:15);}
    boolean act(Frame f,long now){
        // Loading screens have no room labels or battle controls. Remember
        // the room even when a teammate starts the fight on another device.
        if(f.state!=State.UNKNOWN)inTeam=switch(f.state){
            case SYSTEM_MATCH,REMATCH,FULL,WAIT,READY,START -> true;
            default -> false;
        };
        if(f.state!=State.UNKNOWN||playing||settling)unknownSince=-1;
        else if(unknownSince<0)unknownSince=now;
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
        if(f.state==State.FAILED){
            retry=true;
            playing=false;
            flame=0;
            selfAt=enemyAt=-10000;
            painUntil=0;
            punchNext=false;
            java.util.Arrays.fill(retryAfter,0);
            runUntil=0;
            searchStart=-1;
            lostAt=0;
            if(old.state!=State.FAILED||now-lastTap<1500)return false;
            lastTap=now;
            return true;
        }
        if(f.state==State.BATTLE){retry=false;playing=true;lostAt=0;return false;}
        if(playing){
            if(lostAt==0)lostAt=now;
            return false;
        }
        if(retry&&f.state==State.REMATCH){
            if(old.state!=State.REMATCH||now-lastTap<1800)return false;
            lastTap=now;
            return true;
        }
        if(f.state==State.FULL||f.state==State.WAIT||f.state==State.UNKNOWN||f.state!=old.state||
                Math.abs(f.x-old.x)>12||Math.abs(f.y-old.y)>12)return false;
        if(now-lastTap<(f.state==State.START?950:f.state==State.REMATCH?6000:2300))return false;
        lastTap=now;
        return true;
    }
    Frame retryTarget(Frame f){
        if(retry&&f.state==State.REMATCH)
            return new Frame(State.START,f.x+Math.round(958*f.sx),f.y-Math.round(60*f.sy),0,0,f.sx,f.sy);
        return f;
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
    static final float MAP_STEP=.133f;
    static boolean shiftRight(GlyphFinder.Result r,int width){
        if(r.challenge!=null||r.challengeAmbiguous||r.raid==null||r.ambiguous||r.raid.x>=width*.71f)return false;
        // At the edge only Trial and Raid may remain legible. This pair
        // permits a small pan, never a tap or a relaxed village check.
        return r.village()||r.trial!=null&&!r.trialAmbiguous
                &&r.raid.x-r.trial.x>width*.04f&&r.raid.x-r.trial.x<width*.14f
                &&r.raid.y>r.trial.y&&r.raid.y-r.trial.y<width*.09f;
    }
    static Frame inspect(int[] p,int w,int h,boolean street){
        for(float k:new float[]{0,h/1216f,w/2640f}){
            float sx=k==0?w/2640f:k,sy=k==0?h/1216f:k;
            View v=new View(p,w,h,sx,sy);
            if(v.has(COUNTDOWN)&&v.has(FLIP_NOTE))return v.frame(State.CARDS,0,0);
            if(v.has(PRIZE_LEFT)&&v.has(PRIZE_RIGHT))return v.frame(State.PRIZE,1315,955);
            if(v.failed())return v.frame(State.FAILED,1320,470);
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
            for(int x=base-3;x<=base+3;x++){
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
            }
            return false;
        }
        // Locate the cyan player ellipse and the warm core with red flanks at enemy feet.
        int pixel(int x,int y){
            int ix=Math.round(w/2f+(x-1320)*sx),iy=Math.round(h/2f+(y-608)*sy);
            return ix<0||ix>=w||iy<0||iy>=h?0:p[iy*w+ix];
        }
        boolean failed(){
            int ink=0,letters=0;
            for(int y=360;y<=535;y+=35)for(int x=1050;x<=1610;x+=80){
                int c=pixel(x,y),r=c>>16&255,g=c>>8&255,b=c&255;
                if(r<16&&g<20&&b<28)ink++;
                if(r>42&&r<150&&Math.abs(r-g)<12&&b-r>=21&&b-r<=46)letters++;
            }
            return letters>=17&&ink>=6;
        }
        int prompt(){
            int green=0,gold=0,white=0;
            for(int y=262;y<=306;y+=3)for(int x=620;x<1580;x+=3){
                if(x>=875&&x<1480)continue;
                int c=pixel(x,y),r=c>>16&255,g=c>>8&255,b=c&255;
                if(x<875){if(r>195&&g>195&&b>195)white++;}
                else if(g>155&&g-r>48&&g-b>30)green++;
                else if(r>185&&g>145&&g-b>70)gold++;
            }
            if(white<120)return 0;
            return green>55&&green>gold*2?-1:gold>55&&gold>green*2?1:0;
        }
        int health(){
            int end=0;
            for(int x=125;x<=297;x+=2){
                int hits=0;
                for(int y=68;y<=76;y+=2){
                    int c=pixel(x,y),r=c>>16&255,g=c>>8&255,b=c&255;
                    if(r>163&&r-b>80&&g>46&&g-b>18)hits++;
                }
                if(hits>=3)end=x-123;
            }
            return end==0?-1:end;
        }
        boolean woodReady(){
            int gold=0;
            for(int y=1034;y<=1118;y+=4)for(int x=1840;x<=1912;x+=4){
                int c=pixel(x,y),r=c>>16&255,g=c>>8&255,b=c&255;
                if(r>105&&g>72&&r-b>58&&g-b>35&&r>g&&r-g<80)gold++;
            }
            return gold>=30;
        }
        int buttons(){
            int orange=0,skin=0;
            for(int y=23;y<=42;y+=3)for(int x=37;x<=96;x+=3){
                int c=pixel(x,y),r=c>>16&255,g=c>>8&255,b=c&255;
                if(r>165&&r-g>48&&g-b>38)orange++;
            }
            for(int y=68;y<=95;y+=3)for(int x=54;x<=82;x+=3){
                int c=pixel(x,y),r=c>>16&255,g=c>>8&255,b=c&255;
                if(r>165&&g>145&&r-b>25&&r-b<85)skin++;
            }
            int mask=orange>=36&&skin>=34?PAIN:0;
            // Pain has a cyan charge overlay until the purple ultimate is ready.
            if((mask&PAIN)!=0){
                int purple=0;
                for(int y=-46;y<=46;y+=4)for(int x=-46;x<=46;x+=4){
                    if(x*x+y*y>=2116)continue;
                    int c=pixel(2354+x,728+y),r=c>>16&255,g=c>>8&255,b=c&255;
                    if(b>115&&b-r>22&&b-g>28&&r>62)purple++;
                }
                if(purple>=65)mask|=1<<Key.ULTIMATE.ordinal();
            }
            // Ignore the coloured border and the yellow cooldown digit.
            for(Key k:new Key[]{Key.ULTIMATE,Key.FIRST,Key.SECOND}){
                if(k==Key.ULTIMATE&&(mask&PAIN)!=0)continue;
                int colour=0;
                for(int y=-45;y<=45;y+=5)for(int x=-45;x<=45;x+=5){
                    if(x*x+y*y>2025||Math.abs(x)<18)continue;
                    int c=pixel(k.x+x,k.y+y),r=c>>16&255,g=c>>8&255,b=c&255;
                    if(Math.max(r,b)>115&&Math.abs(r-b)>48&&!(r>170&&g>130&&b<65))colour++;
                }
                if(colour>=18)mask|=1<<k.ordinal();
            }
            return mask;
        }
        boolean sealPrompt(){
            int gold=0,left=0,right=0;
            for(int y=263;y<=305;y+=3)for(int x=1035;x<1600;x+=3){
                int c=pixel(x,y),r=c>>16&255,g=c>>8&255,b=c&255;
                if(x>=1180&&x<=1290&&r>175&&g>135&&g-b>75)gold++;
                if(r>190&&g>190&&b>190){
                    if(x<1140)left++;
                    if(x>1380)right++;
                }
            }
            return gold>50&&left>50&&right>110;
        }
        Frame seal(Frame f){
            int px=f.x,py=f.y;
            if(f.sight!=null){px=f.sight.selfX;py=f.sight.selfY;}
            // White seal glyph on a blue pad. Ignore the fixed ultimate button.
            int best=0,tx=0,ty=0;
            for(int cy=690;cy<=800;cy+=10)for(int cx=20;cx<2630;cx+=16){
                int white=0,blue=0;
                for(int j=-25;j<=25;j+=5)for(int i=-78;i<=78;i+=6){
                    int x=cx+i,y=cy+j;
                    if(Math.abs(x-2354)<100)continue;
                    int c=pixel(x,y),r=c>>16&255,g=c>>8&255,b=c&255;
                    if(b>225&&g>216&&r>174&&b-r>8)white++;
                    if(b>175&&g>120&&b-r>80&&b-g>25)blue++;
                }
                int score=white+blue;
                if(white>=18&&blue>=21&&score>best){best=score;tx=cx;ty=cy;}
            }
            int x=tx==0?0:Math.round(w/2f+(tx-1320)*sx);
            int y=ty==0?0:Math.round(h/2f+(ty-608)*sy);
            return new Frame(State.BATTLE,0,0,0,0,sx,sy,0,0,SEAL,new Sight(px,py,x,y));
        }
        Frame battle(){
            int side=prompt();
            Frame f=locate();
            if(sealPrompt())return seal(f);
            return new Frame(f.state,f.x,f.y,f.vx,f.vy,sx,sy,f.arrow,side,buttons()|(woodReady()?SUB_READY:0),f.sight,health());
        }
        Frame locate(){
            boolean left=arrowAt(-1),right=arrowAt(1);
            int arrow=left==right?0:left?-1:1;
            int purple=0;
            for(int i=360;i<2250;i+=30){
                int c=pixel(i,66),r=c>>16&255,g=c>>8&255,b=c&255;
                if(b>g+40&&r>g+24)purple++;
            }
            boolean poison=purple>=12;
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
            for(int y=h*44/100;y<h*99/100;y+=2)for(int x=w/60;x<w*97/100;x+=2){
                if((x<w*.2&&y<h*.53)||(x>w*.67&&y>h*.83&&x<w*.86))continue;
                int c=p[y*w+x],r=c>>16&255,g=c>>8&255,b=c&255;
                if(!(x>w*.53&&x<w*.61&&y>h*.79)&&b>172&&g>155&&b-r>93&&g-r>84&&b-g<26){
                    for(int off:offsets){
                        int pos=y*w+x-off;
                        if(pos>=0&&pos<p.length)votes[pos]++;
                    }
                }
                if((poison?r<=202||g<=102||r-b<=82:r<=225||g<=125||r-b<=100)||y>h*.906&&x>w*.20&&x<w*.60)continue;
                if((x>w*.76&&x<w*.95&&y>h*.72)||x>w*.84&&x<w*.94&&y>h*.52&&y<h*.69)continue;
                int n=0,red=0;
                for(int j=-5;j<=5;j++)for(int i=-14;i<=14;i++){
                    int xx=x+i*step,yy=y+j*step;
                    if(xx<0||xx>=w||yy<0||yy>=h)continue;
                    int z=p[yy*w+xx],u=z>>16&255,v=z>>8&255,t=z&255;
                    if(Math.abs(i)>7){
                        if(u>155&&u-v>80&&v<130){red++;n++;}
                    }else if(poison?u>202&&v>102&&u-t>82:u>225&&v>120&&u-t>95)n++;
                }
                int slot=y/cell*cols+x/cell;
                if(red>=16&&n>=65&&n>strength[slot]){
                    strength[slot]=n;
                    markers[slot]=y*w+x;
                }
            }
            for(int y=h*46/100;y<h*99/100;y+=3)for(int x=w/20;x<w*95/100;x+=3){
                if(x>w*.72&&x<w*.93&&y>h*.59)continue;
                int total=0;
                for(int j=y-4;j<=y+4;j++)for(int i=x-4;i<=x+4;i++)total+=votes[j*w+i];
                if(total<28)continue;
                // Ice pillars extend well above and below a foot ring.
                int spill=0;
                for(int j=-75;j<=75;j+=150)for(int i=-90;i<=90;i+=15){
                    int yy=y+Math.round(j*sy),xx=x+Math.round(i*sx);
                    if(yy<0||yy>=h||xx<0||xx>=w)continue;
                    int c=p[yy*w+xx],r=c>>16&255,g=c>>8&255,b=c&255;
                    if(b>190&&g>145&&b-r>45)spill++;
                }
                total=total*3/(3+spill);
                if(total>self){self=total;px=x;py=y;}
            }
            double best=Double.NEGATIVE_INFINITY;
            for(int i=0;i<markers.length;i++){
                if(markers[i]==0)continue;
                int x=markers[i]%w,y=markers[i]/w;
                double value=strength[i]-(self<28?0:.25*Math.hypot((x-px)/sx,2*(y-py)/sy));
                if(value>best){best=value;enemy=strength[i];tx=x;ty=y;}
            }
            // A tornado tints the ring blue. Allow partial arcs near a confirmed red pad,
            // including gaps between the skill buttons, but exclude the icons themselves.
            if(self<28&&enemy>=65){
                int bestArc=0;
                for(int y=Math.max(0,ty-Math.round(210*sy));y<Math.min(h,ty+210*sy);y+=3)
                    for(int x=Math.max(0,tx-Math.round(900*sx));x<Math.min(w,tx+900*sx);x+=3){
                        int hits=0;
                        for(int off:offsets){
                            int at=y*w+x+off;
                            if(at<0||at>=p.length||Math.abs(at%w-x)>110*sx)continue;
                            float u=(at%w-w/2f)/sx+1320,v=(at/w-h/2f)/sy+608;
                            if(Math.abs(u-2354)<106&&Math.abs(v-728)<106||
                               Math.abs(u-2132)<81&&Math.abs(v-841)<81||
                               Math.abs(u-2337)<124&&Math.abs(v-995)<124||
                               Math.abs(u-2105)<82&&Math.abs(v-1080)<82)continue;
                            int c=p[at],r=c>>16&255,g=c>>8&255,b=c&255;
                            if(b>195&&g>158&&g-r>48&&b-r>82&&b-g<65)hits++;
                        }
                        if(hits>bestArc){bestArc=hits;px=x;py=y;}
                    }
                if(bestArc>=4)self=28;
            }
            // Refine ring centers instead of steering towards a bright rim pixel.
            if(self<28||enemy<65)return new Frame(State.BATTLE,0,0,0,0,sx,sy,arrow,0,0,
                    new Sight(self>=28?px:0,self>=28?py:0,tx,ty));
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





