package cn.local.squadpilot;

import java.util.ArrayList;
import java.util.Comparator;

/** Pure ARGB reader. Every touch target is a measured center in this frame. */
final class DuelHud {
    static final int STICK_TRAVEL=94;
    static final class Point {
        final int x,y;
        Point(int x,int y){this.x=x;this.y=y;}
        double distance(Point q){return Math.hypot(q.x-x,q.y-y);}
        @Override public String toString(){return x+","+y;}
    }
    final Point punch,stick,substitute,self,enemy;
    final Point[] skills;
    final int leftHp,rightHp,leftCharges,rightCharges;
    final long combo;
    final long practiceFace,leftFace,rightFace;
    enum Effect { NONE, OVERHEAD, SMOKE, SHADOW }
    static final class Cues {
        static final Cues NONE=new Cues(null,null,false,false);
        final Point summon,scroll;
        // Steering only. When exactly one ring is missing this is a
        // partial arc of that ring, never an attack position.
        final Point partialRing;
        final boolean damage,burst,redFlare,highDigits;
        final float light,air;
        final int reserve,trailX,enemyFlash;
        final Effect effect;
        Cues(Point summon,Point scroll,boolean damage,boolean burst){
            this(summon,scroll,damage,burst,burst?1f:0f);
        }
        Cues(Point summon,Point scroll,boolean damage,boolean burst,float light){
            this(summon,scroll,damage,burst,light,0);
        }
        Cues(Point summon,Point scroll,boolean damage,boolean burst,float light,float air){
            this(summon,scroll,damage,burst,light,air,-1);
        }
        Cues(Point summon,Point scroll,boolean damage,boolean burst,float light,float air,int reserve){
            this(summon,scroll,damage,burst,light,air,reserve,-1);
        }
        Cues(Point summon,Point scroll,boolean damage,boolean burst,float light,float air,int reserve,int trailX){
            this(summon,scroll,damage,burst,light,air,reserve,trailX,0);
        }
        Cues(Point summon,Point scroll,boolean damage,boolean burst,float light,float air,int reserve,int trailX,int enemyFlash){
            this(summon,scroll,damage,burst,light,air,reserve,trailX,enemyFlash,Effect.NONE);
        }
        Cues(Point summon,Point scroll,boolean damage,boolean burst,float light,float air,int reserve,int trailX,int enemyFlash,Effect effect){
            this(summon,scroll,damage,burst,light,air,reserve,trailX,enemyFlash,effect,null);
        }
        Cues(Point summon,Point scroll,boolean damage,boolean burst,float light,float air,int reserve,int trailX,int enemyFlash,Effect effect,Point partialRing){
            this(summon,scroll,damage,burst,light,air,reserve,trailX,enemyFlash,effect,partialRing,false);
        }
        Cues(Point summon,Point scroll,boolean damage,boolean burst,float light,float air,int reserve,int trailX,
                int enemyFlash,Effect effect,Point partialRing,boolean redFlare){
            this(summon,scroll,damage,burst,light,air,reserve,trailX,enemyFlash,effect,partialRing,redFlare,false);
        }
        Cues(Point summon,Point scroll,boolean damage,boolean burst,float light,float air,int reserve,int trailX,
                int enemyFlash,Effect effect,Point partialRing,boolean redFlare,boolean highDigits){
            this.highDigits=highDigits;
            this.redFlare=redFlare;
            this.partialRing=partialRing;
            this.effect=effect;
            this.enemyFlash=enemyFlash;
            this.trailX=trailX;
            this.summon=summon;this.scroll=scroll;this.damage=damage;this.burst=burst;
            this.light=light;this.air=air;this.reserve=reserve;
        }
    }
    final Cues cues;
    private final float buttonScale;
    final boolean down,wide;
    final DuelPose.State pose;
    final float scale;
    DuelHud(Point punch,Point stick,Point substitute,Point[] skills,Point self,Point enemy,int leftHp,int rightHp,float scale,boolean down){
        this(punch,stick,substitute,skills,self,enemy,leftHp,rightHp,scale,down,-1,-1,0,scale,0,0,0);
    }
    DuelHud(Point punch,Point stick,Point substitute,Point[] skills,Point self,Point enemy,int leftHp,int rightHp,
            float scale,boolean down,int leftCharges,int rightCharges,long combo,float buttonScale,
            long practiceFace,long leftFace,long rightFace){
        this(punch,stick,substitute,skills,self,enemy,leftHp,rightHp,scale,down,leftCharges,rightCharges,combo,
                buttonScale,practiceFace,leftFace,rightFace,Cues.NONE);
    }
    DuelHud(Point punch,Point stick,Point substitute,Point[] skills,Point self,Point enemy,int leftHp,int rightHp,
            float scale,boolean down,int leftCharges,int rightCharges,long combo,float buttonScale,
            long practiceFace,long leftFace,long rightFace,Cues cues){
        this(punch,stick,substitute,skills,self,enemy,leftHp,rightHp,scale,down,leftCharges,rightCharges,combo,
                buttonScale,practiceFace,leftFace,rightFace,cues,down?DuelPose.State.DOWN:
                        enemy==null?DuelPose.State.UNKNOWN:DuelPose.State.VISIBLE);
    }
    DuelHud(Point punch,Point stick,Point substitute,Point[] skills,Point self,Point enemy,int leftHp,int rightHp,
            float scale,boolean wide,int leftCharges,int rightCharges,long combo,float buttonScale,
            long practiceFace,long leftFace,long rightFace,Cues cues,DuelPose.State pose){
        this.cues=cues;this.pose=pose;this.wide=wide;
        this.punch=punch;this.stick=stick;this.substitute=substitute;this.skills=skills;
        this.self=self;this.enemy=enemy;this.leftHp=leftHp;this.rightHp=rightHp;this.scale=scale;this.down=pose==DuelPose.State.DOWN;
        this.leftCharges=leftCharges;this.rightCharges=rightCharges;
        this.combo=combo;this.buttonScale=buttonScale;
        this.practiceFace=practiceFace;this.leftFace=leftFace;this.rightFace=rightFace;
    }
    DuelHud withoutEnemy(){
        return new DuelHud(punch,stick,substitute,skills,self,null,leftHp,rightHp,scale,false,
                leftCharges,rightCharges,combo,buttonScale,practiceFace,leftFace,rightFace,cues,DuelPose.State.UNKNOWN);
    }
    boolean support(Point key,boolean summon){
        if(key==null||key!=(summon?cues.summon:cues.scroll))return false;
        float up=(punch.y-key.y)/buttonScale;
        return Math.abs(key.x-punch.x)<25*buttonScale&&(summon?up>=310&&up<=389:up>=221&&up<=279);
    }
    // Positive allowlist for the two small keys to the left of basic attack.
    // Never spend the substitution reserve on the upper ultimate key.
    boolean ordinary(Point key){
        float x=(punch.x-key.x)/buttonScale,y=(key.y-punch.y)/buttonScale;
        if(!ordinaryPosition(x,y))return false;
        for(Point current:skills)if(current==key)return true;
        return false;
    }
    private static boolean ordinaryPosition(float x,float y){
        return x>=70&&x<=155&&y>=-103&&y<=86&&Math.abs(y)>=15
                &&Math.abs(x-(y<0?103:115))<31&&(y>0||Math.abs(y+76)<34);
    }
    @Override public String toString(){
        return "hp="+leftHp+"/"+rightHp+" meter="+leftCharges+"/"+rightCharges+" down="+down+" stick="+stick+" punch="+punch+" sub="+substitute+" skills="+
                java.util.Arrays.toString(skills)+" summon="+cues.summon+" scroll="+cues.scroll+
                " damage="+cues.damage+" burst="+cues.burst+" blue="+self+" red="+enemy+" pose="+pose+
                " ownAir="+Math.round(100*cues.air)+" reserve="+cues.reserve+" effect="+cues.effect;
    }
    static DuelHud inspect(int[] p,int w,int h){
        return new Tracker().inspectFrame(p,w,h);
    }
    // Keep button centers only. Every frame must independently pass the
    // bar, rim, icon and cooldown tests, even when the layout is unchanged.
    static final class Tracker {
        private int width,height,age;
        private byte[] mask;
        private Point punch,stick,previousSelf,previousEnemy;
        // Used solely for color sampling. Never supply this to a targeting path.
        private Point flareOrigin,damageOrigin;
        private int hiddenFrames;
        private int obscured;
        private Point[] keys;
        DuelHud inspectFrame(int[] p,int w,int h){
            return inspectFrame(p,w,h,false);
        }
        DuelHud inspectFrame(int[] p,int w,int h,boolean practice){
            if(p==null||w<=h||h<300||w>p.length/h)return null;
            if(w!=width||h!=height)previousSelf=previousEnemy=flareOrigin=damageOrigin=null;
            if(w!=width||h!=height||age>=6)reset();
            width=w;height=h;
            DuelHud hud=new Reader(p,w,h).read(this,practice);
            previousSelf=hud==null?null:hud.self;
            previousEnemy=hud==null?null:hud.enemy;
            if(previousSelf!=null){flareOrigin=previousSelf;obscured=0;}
            else if(hud==null||++obscured>=3)flareOrigin=null;
            if(previousSelf!=null){damageOrigin=previousSelf;hiddenFrames=0;}
            else if(hud==null||++hiddenFrames>=10)damageOrigin=null;
            if(hud==null)reset();
            return hud;
        }
        private void reset(){age=0;keys=null;punch=stick=null;}
    }
    private static final class Reader {
        final int[] p;
        final int w,h;
        final float fit;
        Reader(int[] p,int w,int h){this.p=p;this.w=w;this.h=h;fit=Math.min(h/608f,w/1060f);}
        static int red(int c){return c>>16&255;}
        static int green(int c){return c>>8&255;}
        static int blue(int c){return c&255;}
        static int peak(int c){return Math.max(red(c),Math.max(green(c),blue(c)));}
        static boolean gold(int c){
            int r=red(c),g=green(c);
            return r>=152&&g>110&&r-g>8&&r-g<88&&g-blue(c)>49;
        }
        // Long, nearly uniform orange life bars on opposite sides, above the fighters.
        int bar(int from,int to,float s,boolean practice){
            int best=0;
            int cy=Math.round(h*.5f-253*s),delta=Math.round(6*s);
            for(int y=cy-delta;y<=cy+delta;y++){
                int purple=0; int first=-1,last=-1;
                for(int x=from;x<to;x++){
                    int c=p[y*w+x],r=red(c),g=green(c),b=blue(c);
                    if(practice&&b>145&&b-r>18&&r>72&&r-g>52&&g<100){
                        if(++purple>=10*s)best=Math.max(best,purple);
                    }else purple=0;
                    if(r>194&&g>54&&g<119&&r-g>103&&g-b>23){
                        if(first<0||x-last>fit*18)first=x;
                        last=x;
                        best=Math.max(best,last-first+1);
                    }
                }
            }
            return best;
        }
        // Lit diamonds fill from the portrait inwards in both layouts.
        // Reject holes and obscured slots instead of counting them as spent.
        int charges(int side,float s,boolean practice){
            int count=0;
            for(int i=0;i<4;i++){
                int x=Math.round(w*.5f+side*((practice?457:486)-17.25f*i)*s);
                int y=Math.round(h*.5f-(practice?237:234)*s);
                int lit=0,empty=0;
                for(int u=-2;u<=2;u++)for(int v=-2;v<=2;v++){
                    int c=p[(y+Math.round(v*s))*w+x+Math.round(u*s)];
                    if(green(c)>145&&(blue(c)>185||red(c)>185))lit++;
                    if(blue(c)>60&&blue(c)-red(c)>30&&green(c)<120&&red(c)<70)empty++;
                }
                if(lit>=15&&i==count)count++;
                else if(empty<15)return -1;
            }
            return count;
        }
        // The left hit counter has mint lettering on a black ink stroke.
        // Only changes to the numeral matter; its value is not a hit timer.
        long combo(float s){
            int ink=0,letters=0;
            long digits=0;
            for(int y=0;y<80;y+=2){
                int row=Math.round(h*.5f+(y-134)*s)*w;
                for(int x=0;x<240;x+=2){
                    int c=p[row+Math.round(w*.5f+(x-420)*s)];
                    if(peak(c)<40)ink++;
                    if(x>=152&&green(c)>160&&green(c)-red(c)>44&&blue(c)>75)letters++;
                    if(x>=60&&x<140&&green(c)>155&&blue(c)>90&&green(c)>=red(c))
                        digits|=1L<<((y/10)*8+(x-60)/10);
                }
            }
            return ink>=1150&&letters>=48&&Long.bitCount(digits)>=4?digits:0;
        }
        // Compare coarse light/dark and warm/cool patches inside the portrait.
        // Portraits keep the same orientation on both sides.
        long face(int side,boolean practice,float s){
            int[] shades=new int[30];
            int sum=0,min=255,max=0;
            long tint=0;
            for(int i=0;i<30;i++){
                float dx=(i%6-2.5f)*6,dy=(i/6-2)*8;
                int x=Math.round(w*.5f+((practice?side*505:side<0?-533:525)+dx)*s);
                int y=Math.round(h*.5f+((practice?-261:-259)+dy)*s);
                if(x<3*s||x>=w-3*s||y<3*s||y>=h-3*s)return 0;
                int light=0,warm=0;
                for(int u=-2;u<=2;u+=2)for(int v=-2;v<=2;v+=2){
                    int c=p[(y+Math.round(v*s))*w+x+Math.round(u*s)];
                    light+=red(c)+green(c)*2+blue(c);
                    warm+=red(c)-blue(c);
                }
                if(warm>9*24)tint|=1L<<(30+i);
                int v=shades[i]=light/36;
                sum+=v;min=Math.min(min,v);max=Math.max(max,v);
            }
            if(max-min<45)return 0;
            for(int i=0;i<30;i++)if(shades[i]*30>sum)tint|=1L<<i;
            return tint;
        }
        int[] circle(float radius,int n){
            int[] a=new int[n];
            for(int i=0;i<n;i++){
                double angle=2*Math.PI*i/n;
                a[i]=(int)Math.round(Math.cos(angle)*radius)+w*(int)Math.round(Math.sin(angle)*radius);
            }
            return a;
        }
        // The attack key has a large ink rim surrounding a gold fist. Search
        // independently of the HP bars so the user's button scale can differ.
        Point punch;
        float size;
        int start(int lower,int center,int margin){
            return lower+3*Math.max(0,(center-margin-lower)/3);
        }
        void findPunch(Point prior){
            int best=0;
            for(float s=fit*.62f;s<=fit*1.4f;s*=1.055f){
                int[] rim=circle(59*s,24),mid=circle(25*s,16),core=circle(13*s,16);
                int m=(int)Math.ceil(60*s);
                int y0=prior==null?h/2:start(h/2,prior.y,12),y1=prior==null?h-m:Math.min(h-m,prior.y+13);
                int x0=prior==null?w*3/5:start(w*3/5,prior.x,12),x1=prior==null?w-m:Math.min(w-m,prior.x+13);
                for(int y=y0;y<y1;y+=3)for(int x=x0;x<x1;x+=3){
                    int i=y*w+x;
                    if(!gold(p[i])&&!gold(p[i+core[4]]))continue;
                    int g=0,d=0;
                    for(int j:mid)if(gold(p[i+j]))g++;
                    if(g<6)continue;
                    for(int j:core)if(gold(p[i+j]))g++;
                    if(g<18)continue;
                    for(int j:rim)if(peak(p[i+j])<92)d++;
                    int score=g+2*d;
                    if(d>=18&&score>best){best=score;punch=new Point(x,y);size=s;}
                }
            }
        }
        // On pale ground the translucent knob keeps a stronger blue edge
        // than green. Require both channels around most of the circle.
        Point paleStick(){
            int[] inner=circle(26*fit,16),outer=circle(35*fit,16);
            Point best=null;
            int score=0,travel=(int)Math.ceil(97*fit);
            for(int y=h*3/5;y<h-travel;y+=3)for(int x=travel;x<w*2/5;x+=3){
                int i=y*w+x,c=p[i];
                if(green(c)<160||blue(c)<130||red(c)<green(c)-12||blue(c)>green(c)+10)continue;
                int edges=0,total=0;
                for(int k=0;k<16;k++){
                    int a=p[i+inner[k]],b=p[i+outer[k]];
                    int db=blue(a)-blue(b);
                    if(db>=22&&green(a)-green(b)>=10&&Math.abs(blue(a)-blue(c))<=30){
                        edges++;total+=Math.min(db,55);
                    }
                    if(k-edges>=3)break;
                }
                if(edges>=13&&total>score){score=total;best=new Point(x,y);}
            }
            return best;
        }
        Point stick(Point prior){
            Point found=null;
            int best=0;
            // The gaps in a foreground railing can look like a bright knob.
            // A resting center must allow a full push in any direction.
            int travel=(int)Math.ceil((STICK_TRAVEL+3)*fit);
            for(float s=fit*.62f;s<fit*1.42f;s*=1.08f){
                int[] in=circle(26*s,16),out=circle(35*s,16);
                int m=(int)Math.ceil(36*s);
                int y0=prior==null?h*3/5:start(h*3/5,prior.y,15),y1=prior==null?h-travel:Math.min(h-travel,prior.y+16);
                int x0=start(m,prior==null?travel:Math.max(travel,prior.x-15),0),x1=prior==null?w*2/5:Math.min(w*2/5,prior.x+16);
                for(int y=y0;y<y1;y+=3)for(int x=x0;x<x1;x+=3){
                    int i=y*w+x,c=p[i];
                    if(green(c)<136||blue(c)<105||red(c)<green(c)-12||blue(c)>green(c)+10)continue;
                    int bright=0,edges=0,contrast=0;
                    for(int k=0;k<16;k++){
                        int a=green(p[i+in[k]]),b=green(p[i+out[k]]);
                        if(a>135&&Math.abs(a-green(c))<45)bright++;
                        if(a-b>=24){edges++;contrast+=Math.min(a-b,95);}
                        if(k==7&&edges<5)break;
                    }
                    int score=contrast+edges*36;
                    if(bright>=14&&edges>=13&&score>best){
                        found=new Point(x,y);best=score;
                    }
                }
            }
            return found;
        }
        static final class Key {
            final Point center;
            final float s;
            final int score;
            Key(int x,int y,float s,int score){center=new Point(x,y);this.s=s;this.score=score;}
        }
        // Detect each smaller bezel by radial edges. Keep distinct maxima only.
        ArrayList<Key> keys(Point[] centers){
            ArrayList<Key> list=new ArrayList<>();
            for(float s=size*.78f;s<=size*1.34f;s*=1.055f){
                int[] rim=circle(36*s,24),inside=circle(28*s,24),outer=circle(43*s,24);
                int border=(int)Math.ceil(44*s);
                if(centers==null)scanKeys(list,null,s,rim,inside,outer,border);
                else for(Point center:centers)scanKeys(list,center,s,rim,inside,outer,border);
            }
            list.sort(Comparator.comparingInt((Key key)->key.score).reversed());
            return list;
        }
        void scanKeys(ArrayList<Key> list,Point prior,float s,int[] rim,int[] inside,int[] outer,int border){
            int y0=prior==null?h*2/5:start(h*2/5,prior.y,12),y1=prior==null?h-border:Math.min(h-border,prior.y+13);
            int x0=prior==null?w/2:start(w/2,prior.x,12),x1=prior==null?w-border:Math.min(w-border,prior.x+13);
            for(int y=y0;y<y1;y+=3)for(int x=x0;x<x1;x+=3){
                int i=y*w+x,ink=0,inner=0,edge=0;
                for(int k=0;k<24;k++){
                    int j=(k*7)%24;
                    int c=p[i+rim[j]],v=green(c);
                    if(v<65&&blue(c)<80&&red(c)<165){
                        ink++;
                        if(peak(p[i+inside[j]])-v>57)inner++;
                        if(peak(p[i+outer[j]])-v>55)edge++;
                    }
                    if(k==7&&(ink<5||inner<2))break;
                }
                if(ink<18||inner<9||edge<9)continue;
                Key key=new Key(x,y,s,ink*2+inner+edge);
                if(punch!=null&&punch.distance(key.center)<83*size)continue;
                int k=0;
                while(k<list.size()&&list.get(k).center.distance(key.center)>48*size)k++;
                if(k==list.size())list.add(key);
                else if(list.get(k).score<key.score)list.set(k,key);
            }
        }
        // Some fighters replace the gold fist with a weapon. Two ordinary
        // bezels locate a search region. Require a third bezel above it and
        // measure a large dark outer rim with a contrasting interior there.
        void weapon(ArrayList<Key> keys){
            // A dense effect may provide dozens of spurious small circles.
            // Give the widely spaced substitution / upper key pair priority.
            for(Key sub:keys)for(Key ult:keys){
                float s=(ult.center.x-sub.center.x)/243f;
                if(s<fit*.75f||s>fit*1.27f||sub.center.y<h*.68f
                        ||Math.abs((sub.center.y-ult.center.y)/s-177)>12)continue;
                int cx=sub.center.x+Math.round(233*s),cy=sub.center.y-Math.round(43*s);
                for(Key k:keys)if(ordinaryPosition((cx-k.center.x)/s,(k.center.y-cy)/s)){
                    measureWeapon(cx,cy,s);
                    break;
                }
            }
            if(punch!=null)return;
            for(Key top:keys)for(Key bottom:keys){
                float s=(bottom.center.y-top.center.y)/118f;
                if(s<fit*.75f||s>fit*1.27f||Math.abs(top.center.x-bottom.center.x)>30*s
                        ||bottom.center.y<h*.68f||top.center.x<w*.65f)continue;
                int cx=top.center.x+Math.round(102*s),cy=top.center.y+Math.round(76*s);
                boolean above=false;
                for(Key k:keys)if(Math.abs(k.center.x-cx)<25*s&&
                        Math.abs(k.center.y-cy+135*s)<25*s)above=true;
                if(!above)continue;
                measureWeapon(cx,cy,s);
            }
            if(punch!=null)return;
            // Pale skill borders can disappear in the general bezel scan.
            // Cross-check the substitution and vertical column in that case.
            for(Key sub:keys)for(Key column:keys){
                float s=(column.center.x-sub.center.x)/243f;
                if(s<fit*.75f||s>fit*1.27f||sub.center.y<h*.68f)continue;
                float dy=(sub.center.y-column.center.y)/s;
                if(Math.abs(dy-291)>14&&Math.abs(dy-177)>14)continue;
                int cx=sub.center.x+Math.round(233*s),cy=sub.center.y-Math.round(43*s);
                Key a=paleKey(cx-Math.round(103*s),cy-Math.round(77*s),s);
                Key b=paleKey(cx-Math.round(115*s),cy+Math.round(43*s),s);
                if(a==null&&b==null)continue;
                measureWeapon(cx,cy,s);
                if(punch==null)continue;
                keys.removeIf(k->a!=null&&a.center.distance(k.center)<25*s||b!=null&&b.center.distance(k.center)<25*s);
                if(a!=null)keys.add(a);
                if(b!=null)keys.add(b);
                return;
            }
            // Weapon-form fighters can lose both ordinary rims. Require the
            // substitution, ultimate and scroll triangle plus a measured attack rim.
            for(Key sub:keys)for(Key ult:keys){
                float s=(ult.center.x-sub.center.x)/243f;
                if(s<fit*.82f||s>fit*1.20f||sub.center.y<h*.68f
                        ||Math.abs((sub.center.y-ult.center.y)/s-177)>10)continue;
                for(Key scroll:keys)if(Math.abs(scroll.center.x-ult.center.x)<12*s
                        &&Math.abs((ult.center.y-scroll.center.y)/s-116)<11){
                    measureWeapon(sub.center.x+Math.round(233*s),sub.center.y-Math.round(43*s),s);
                    if(punch!=null)return;
                }
            }
        }
        void practiceWeapon(ArrayList<Key> keys){
            for(Key sub:keys)for(Key scroll:keys){
                float s=(scroll.center.x-sub.center.x)/243f;
                if(s<fit*.9f||s>fit*1.10f||sub.center.y<h*.78f||sub.center.x<w*.65f
                        ||scroll.center.x<w*.82f||Math.abs((sub.center.y-scroll.center.y)/s-291)>9)continue;
                measureWeapon(sub.center.x+Math.round(233*s),sub.center.y-Math.round(43*s),s);
                if(punch!=null)return;
            }
        }
        Key paleKey(int cx,int cy,float s){
            Key best=null;
            int m=(int)Math.ceil(44*s);
            for(int r=32;r<=39;r++){
                int[] rim=circle(r*s,24),in=circle((r-5)*s,24),out=circle((r+4)*s,24);
                for(int y=cy-8;y<=cy+8;y+=2)for(int x=cx-8;x<=cx+8;x+=2){
                    if(x<w/2||x>=w-m||y<h/2||y>=h-m)continue;
                    int at=y*w+x,ink=0,light=0,accent=0,purple=0;
                    for(int i=0;i<24;i++){
                        int border=p[at+rim[i]];
                        if(peak(border)<102)ink++;
                        if(violet(border))purple++;
                        int v=p[at+in[i]];
                        if(peak(v)>180&&blue(v)>red(v))light++;
                        if(peak(p[at+out[i]])>140)accent++;
                    }
                    int score=Math.max(ink*2+light+accent,purple*3+accent);
                    if((ink>=16&&light>=10&&accent>=7||purple>=17)&&(best==null||score>best.score))
                        best=new Key(x,y,s,score);
                }
            }
            return best;
        }
        static boolean violet(int c){
            return blue(c)>115&&blue(c)-green(c)>48&&red(c)-green(c)>39&&blue(c)>red(c)-15;
        }
        int weaponScore;
        // A bright effect can make the inner outline win the fist scan.
        // Recover the actual button spacing from three independent bezels.
        void calibrate(ArrayList<Key> keys){
            for(Key sub:keys){
                float s=(punch.x-sub.center.x)/233f;
                if(s<.78f*fit||s>1.28f*fit||Math.abs((sub.center.y-punch.y)/s-43)>11)continue;
                boolean upper=false,lower=false;
                for(Key k:keys){
                    float dx=(punch.x-k.center.x)/s,dy=(k.center.y-punch.y)/s;
                    if(Math.abs(dx-103)<12&&Math.abs(dy+76)<12)upper=true;
                    if(Math.abs(dx-115)<12&&Math.abs(dy-42)<12)lower=true;
                }
                if(upper&&lower){size=s;return;}
            }
        }
        // A gold patch on the arena floor can also have a dark circular rim.
        // Check the surrounding controls before trusting a candidate.
        boolean layout(ArrayList<Key> keys){
            boolean upper=false,lower=false,ultimate=false,sub=false;
            for(Key k:keys){
                float dx=(punch.x-k.center.x)/size,dy=(k.center.y-punch.y)/size;
                if(ordinaryPosition(dx,dy)){
                    if(dy<0)upper=true;else lower=true;
                }
                if(Math.abs(dx+8)<28&&Math.abs(dy+135)<32)ultimate=true;
                if(Math.abs(dx-233)<39&&Math.abs(dy-43)<32)sub=true;
            }
            return upper&&lower||sub&&ultimate||(upper||lower)&&sub;
        }
        void measureWeapon(int cx,int cy,float s){
                int margin=(int)Math.ceil(77*s);
                for(int radius=52;radius<=66;radius+=2){
                    int[] rim=circle(radius*s,32),in=circle((radius-9)*s,32),out=circle((radius+8)*s,32);
                    for(int y=cy-12;y<=cy+12;y+=2)for(int x=cx-12;x<=cx+12;x+=2){
                        if(x<w*3/5||y<h/2||x>=w-margin||y>=h-margin)continue;
                        int at=y*w+x,dark=0,edges=0,bright=0,quadrants=0,violetEdges=0;
                        for(int k=0;k<32;k++){
                            int v=peak(p[at+rim[k]]);
                            if(peak(p[at+in[k]])>125)bright++;
                            if(v>94)continue;
                            dark++;quadrants|=1<<(k/8);
                            if(violet(p[at+out[k]]))violetEdges++;
                            if(peak(p[at+out[k]])>v+46)edges++;
                        }
                        int score=2*dark+edges+bright-(Math.abs(x-cx)+Math.abs(y-cy))/3;
                        if(quadrants==15&&dark>=18&&edges>=7&&(bright>=6||violetEdges>=9)&&score>weaponScore){
                            weaponScore=score;punch=new Point(x,y);size=s;
                        }
                    }
                }
        }
        // The substitution key has a curved row of orange charges below the wood icon.
        // These are our charges even if the fighters cross sides, and remain
        // readable under cooldown. Require all four slots and a contiguous fill.
        int reserve(Point key,float s){
            if(key==null)return -1;
            int count=0;
            for(int j=0;j<4;j++){
                double angle=.06+j*.31;
                int bright=0,dim=0;
                for(int u=-4;u<=4;u+=2)for(int v=-4;v<=4;v+=2){
                    int x=key.x+(int)Math.round((42*Math.sin(angle)+u)*s);
                    int y=key.y+(int)Math.round((42*Math.cos(angle)+v)*s);
                    if(x<0||x>=w||y<0||y>=h)return -1;
                    int c=p[y*w+x];
                    if(red(c)>210&&green(c)>45&&green(c)<130&&blue(c)<72)bright++;
                    else if(red(c)>85&&red(c)<175&&red(c)-green(c)>55&&green(c)-blue(c)>12)dim++;
                }
                if(bright>=6&&j==count)count++;
                else if(dim<5||bright>1)return -1;
            }
            return count;
        }
        boolean substitution(Key key){
            int hot=0;
            Point a=key.center;
            if(punch.x-a.x<174*size)return false;
            for(int y=16;y<=48;y+=2)for(int x=-9;x<=44;x+=2){
                int r2=x*x+y*y;
                if(r2<35*35||r2>46*46)continue;
                int px=a.x+Math.round(x*key.s),py=a.y+Math.round(y*key.s);
                if(px>=w||py>=h)continue;
                int c=p[py*w+px];
                if(red(c)>176&&red(c)-green(c)>75&&green(c)-blue(c)>23)hot++;
            }
            int wood=0;
            for(int y=-13;y<=13;y+=3)for(int x=-8;x<=8;x+=3){
                int c=p[(a.y+Math.round(y*key.s))*w+a.x+Math.round(x*key.s)];
                if(red(c)>62&&green(c)>48&&red(c)-green(c)<50&&green(c)-blue(c)>24)wood++;
            }
            return hot>=5&&wood>=13&&!cooldown(key);
        }
        // Both a gold cooldown number and the orange seal on a dark
        // background disable a key. Check all four parts of the seal so
        // a colored skill icon or a red edge is not enough to reject it.
        boolean cooldown(Key key){
            int digit=0,colored=0,coreColor=0;
            int dark=0,tl=0,tr=0,bl=0,br=0;
            for(int y=-21;y<=21;y+=2)for(int x=-21;x<=21;x+=2){
                int c=p[(key.center.y+Math.round(y*key.s))*w+key.center.x+Math.round(x*key.s)];
                if(peak(c)<100)dark++;
                else if(red(c)>=150&&red(c)-green(c)>=65&&green(c)>33&&green(c)<175&&green(c)-blue(c)>=17){
                    if(y<0){if(x<0)tl++;else tr++;}
                    else if(x<0)bl++;else br++;
                }
                if(Math.abs(x)<14&&Math.abs(y)<13&&gold(c)&&green(c)>170)digit++;
                if(peak(c)-Math.min(red(c),Math.min(blue(c),green(c)))<=42)continue;
                if(Math.abs(x)>14||Math.abs(y)>14)colored++;
                if(x*x+y*y<=18*18&&!gold(c))coreColor++;
            }
            int ink=tl+tr+bl+br;
            boolean sealed=dark>=215&&ink>=70&&ink<=175&&Math.min(Math.min(tl,tr),Math.min(bl,br))>=10;
            return sealed||colored<10||coreColor<8&&digit<6||digit>=6&&colored<28;
        }
        // Ignore the larger ultimate bezel even when fully lit. The action
        // policy also checks location before allowing either ordinary skill.
        boolean ready(Key key){
            return key.score>=65&&key.s<size*1.11f&&!cooldown(key);
        }
        // The two vertical keys sit above the ultimate. Look for a round
        // bezel and a colored icon, never tap a projected button location.
        Point support(boolean summon){
            int margin=(int)Math.ceil(48*size);
            int left=Math.max(margin,punch.x-Math.round(12*size));
            int right=Math.min(w-1-margin,punch.x+Math.round(23*size));
            int top=Math.max(margin,punch.y-Math.round((summon?389:279)*size));
            int bottom=Math.min(h-1-margin,punch.y-Math.round((summon?310:221)*size));
            int best=0;
            Key found=null;
            for(float s:new float[]{size,size*.94f,size*1.06f}){
                int[] ring=circle(35*s,24),core=circle(24*s,24),outer=circle(41*s,24);
                for(int y=top;y<=bottom;y+=3)for(int x=left;x<=right;x+=3){
                    int at=y*w+x,ink=0,inner=0,edge=0,glow=0,quadrants=0;
                    for(int i=0;i<24;i++){
                        int j=(i*7)%24,c=p[at+ring[j]],v=green(c);
                        if(v<68&&blue(c)<79&&red(c)<166){
                            ink++;
                            quadrants|=1<<(j/6);
                            if(peak(p[at+core[j]])>v+48)inner++;
                            if(peak(p[at+outer[j]])>v+42)edge++;
                        }else if(!summon&&red(c)>180&&red(c)-v>60&&v>27){
                            glow++;quadrants|=1<<(j/6);
                        }
                        if(i==7&&ink+glow<5)break;
                    }
                    if(quadrants!=15||ink+glow<18||inner<7&&glow<8||edge<4&&glow<8)continue;
                    int score=ink*2+inner+edge+glow*3;
                    if(score>best){best=score;found=new Key(x,y,s,score);}
                }
            }
            if(found==null)return null;
            Point k=found.center;
            int colorful=0,number=0,covered=0;
            for(int y=-21;y<=21;y+=2)for(int x=-21;x<=21;x+=2){
                int c=p[(k.y+Math.round(y*found.s))*w+k.x+Math.round(x*found.s)];
                // Flat charcoal overlay or the orange stop control across the icon.
                if(Math.abs(red(c)-35)<8&&Math.abs(green(c)-39)<8&&Math.abs(blue(c)-44)<8
                        ||Math.abs(red(c)-212)<8&&Math.abs(green(c)-72)<8&&Math.abs(blue(c)-42)<8)covered++;
                if(Math.abs(x)<=12&&Math.abs(y)<=12&&gold(c)&&green(c)>170)number++;
                if(peak(c)-Math.min(red(c),Math.min(green(c),blue(c)))>39&&!gold(c))colorful++;
            }
            if(covered>110||colorful<45||number>=6&&colorful<95)return null;
            return k;
        }
        // Incoming damage has red outlined digits above the blue circle.
        // Require several thin, separated strokes on multiple nearby rows.
        boolean damage(Point actor,float s,boolean high){
            if(actor==null)return false;
            int d=Math.max(2,Math.round(4*s)),rows=0;
            int left=Math.max(d,actor.x-Math.round(177*s)),right=Math.min(w-d,actor.x+Math.round(177*s));
            int top=high?Math.max(h/8,actor.y-Math.round(400*s)):Math.max(h/5,actor.y-Math.round(270*s));
            for(int y=top;y<actor.y-(high?235:67)*s;y+=d){
                int segments=0,first=-1,last=0;
                for(int x=left;x<right;x++){
                    int n=y*w+x,c=p[n];
                    if(red(c)<169||green(c)>109||red(c)-green(c)<106||blue(c)>97)continue;
                    if(Math.min(peak(p[n-d]),peak(p[n+d]))>101)continue;
                    if(first<0||x-last>37*s){first=x;segments=1;}
                    else if(x-last>2*s)segments++;
                    last=x;
                    if(segments>=5&&last-first>49*s)break;
                }
                if(segments>=5&&last-first>49*s){if(++rows>=3)return true;}
                else rows=Math.max(0,rows-1);
            }
            return false;
        }
        // Sample contiguous columns, excluding the top overlay, side bars and
        // skill icons. Pale smoke and black effects can have no bright core.
        Effect effect(Point self,Point enemy,float s){
            if(self==null)return Effect.NONE;
            int left=Math.max(0,(w-Math.round(1070*s))/2),right=Math.min(w-left,punch.x-Math.round(76*size));
            int run=0;
            for(int dx=-144;dx<=144;dx+=12){
                int x=self.x+Math.round(dx*s),dark=0;
                if(x<left||x>=right)continue;
                for(int dy=200;dy<=312;dy+=8){
                    int y=self.y-Math.round(dy*s);
                    if(y<h*.26f)break;
                    // The shaded bench in the arena often reaches 40-55.
                    if(peak(p[y*w+x])<32)dark++;
                }
                run=dark>=8?run+1:0;
                if(run>=14)return Effect.OVERHEAD;
            }
            if(enemy==null){
                // A wide plume can cover the red ring for the entire wind-up.
                // Without a target, require a much denser, wider neutral patch.
                for(int dir=-1;dir<=1;dir+=2)
                    if(laneEffect(self,self.y,dir,155,530,s,left,right,true)==Effect.SMOKE)return Effect.SMOKE;
                return Effect.NONE;
            }
            if(Math.abs(enemy.y-self.y)>90*s)return Effect.NONE;
            int gap=Math.round(Math.abs(enemy.x-self.x)/s);
            return laneEffect(self,enemy.y,enemy.x>self.x?1:-1,Math.max(90,gap-300),gap+50,s,left,right,false);
        }
        Effect laneEffect(Point self,int floor,int dir,int from,int to,float s,int left,int right,boolean obscured){
            int smoke=0,shadow=0;
            for(int k=from;k<to;k+=10){
                int x=self.x+dir*Math.round(k*s),pale=0,black=0;
                if(x<left||x>=right)continue;
                for(int j=36;j<=204;j+=8){
                    int y=floor-Math.round(j*s);
                    if(y<h*.26f)break;
                    if(x>punch.x-165*size&&y>punch.y-170*size)continue;
                    int c=p[y*w+x],v=peak(c);
                    if(v>=164&&v-Math.min(red(c),Math.min(green(c),blue(c)))<=20)pale++;
                    if(v<22)black++;
                }
                smoke=pale>=(obscured?17:10)?smoke+1:0;
                shadow=black>=6?shadow+1:0;
                if(smoke>=(obscured?20:10))return Effect.SMOKE;
                if(!obscured&&shadow>=8)return Effect.SHADOW;
            }
            return Effect.NONE;
        }
        // Find a coherent bright band between the actors at torso height.
        // Exclude both sprites, the ground rings and the fixed button area.
        int trail(Point self,Point enemy,float s){
            if(self==null||enemy==null||Math.abs(enemy.y-self.y)>90*s||
                    Math.abs(enemy.x-self.x)<195*s)return -1;
            int dir=enemy.x>self.x?1:-1,run=0;
            for(int k=60;k<Math.min(660,Math.abs(enemy.x-self.x)/s-45);k+=8){
                int x=self.x+dir*Math.round(k*s);
                int bright=0;
                for(int j=32;j<=150;j+=6){
                    int y=self.y-Math.round(j*s);
                    if(y<h/4||x<0||x>=w||x>punch.x-165*size&&y>punch.y-170*size)continue;
                    int c=p[y*w+x],r=red(c),g=green(c),b=blue(c);
                    if(r>245&&g>218&&b>162||b>236&&g>177&&b-r>72||
                            r>239&&g>85&&g<185&&g-b>54||b>235&&r>162&&b-g>78)bright++;
                }
                run=bright>=4?run+1:0;
                if(run>=3)return x;
            }
            return -1;
        }
        // A broad flash or fire trail at body height is a warning only.
        // Combat checks for self attacks, movement and recent hits as well.
        // Deep red skill auras are missed by the white/orange flash detector.
        // Sample above the ring, excluding the right-side keys and narrow digits.
        boolean redFlare(Point actor,float s){
            if(actor==null)return false;
            int columns=0;
            for(int x=-120;x<=120;x+=12){
                int u=actor.x+Math.round(x*s);
                if(u<0||u>=w||u>=punch.x-80*size)continue;
                int redPixels=0;
                for(int y=30;y<=192;y+=6){
                    int v=actor.y-Math.round(y*s);
                    if(v<0)break;
                    int c=p[v*w+u],r=red(c);
                    if(r>=155&&r-green(c)>=100&&r-blue(c)>=80)redPixels++;
                }
                if(redPixels>=8&&++columns>=6)return true;
            }
            return false;
        }
        int flashColumns(Point actor,float s){
            if(actor==null)return 0;
            int columns=0;
            for(int x=-150;x<=150;x+=12){
                int u=actor.x+Math.round(x*s),bright=0;
                if(u<0||u>=w||u>=punch.x-80*size)continue;
                for(int y=24;y<=174;y+=6){
                    int v=actor.y-Math.round(y*s);
                    if(v<0)break;
                    int c=p[v*w+u],r=red(c),g=green(c),b=blue(c);
                    if(r>=242&&g>=202&&b>=118||b>=242&&g>=186&&b-r>=48
                            ||r>=229&&g>=71&&g<185&&g-b>42)bright++;
                }
                if(bright>=7)columns++;
            }
            return columns;
        }
        // A prone fighter has a broad horizontal contour just above the floor
        // and little upright silhouette. Treat this as a cue, not a game timer.
        boolean prone(Point enemy,Point self,float s){
            if(enemy==null&&self==null)return false;
            // A knockdown on top of us can leave only the blue circle visible.
            // In that case require a wide body with clear space on both sides.
            Point center=enemy!=null?enemy:new Point(self.x,self.y+Math.round(10*s));
            int lower=0,upper=0,flash=0,body=0,left=0,right=0;
            int d=Math.max(1,Math.round(4*s));
            for(int x=-120;x<=120;x+=8){
                int px=center.x+Math.round(x*s);
                if(px<d||px>=w-d)continue;
                int low=0,high=0,dark=0,floor=0,above=0;
                for(int y=4;y<=167;y+=4){
                    int py=center.y-Math.round(y*s);
                    if(py<d)break;
                    int at=py*w+px;
                    int v=green(p[at]);
                    if(y>=44&&v>238)flash++;
                    if(y<=64&&v<114)dark++;
                    if(y<=48)floor+=v;
                    if(y>=72&&y<=104)above+=v;
                    int edge=Math.max(Math.abs(v-green(p[at-d*w])),Math.abs(v-green(p[at-d])));
                    if(edge>=42&&v<155){
                        if(y<=64)low++;
                        if(y>=84)high++;
                    }
                }
                if(low>=2&&Math.abs(x)<=88)lower++;
                if(high>=2&&Math.abs(x)<=56)upper++;
                if(dark>=7){
                    body++;
                    if(above/9-floor/12>45){
                        if(x<=-48)left++;
                        if(x>=48)right++;
                    }
                }
            }
            // Bright slash effects across standing legs resemble a prone body.
            if(flash>85)return false;
            if(enemy!=null&&lower>=13&&upper<=4)return true;
            return body>=25&&left>=3&&right>=3;
        }
        DuelHud read(Tracker tracker,boolean practice){
            float s=fit;
            int left=bar(w/12,w*36/100,s,practice),right=bar(w*64/100,w-w/12,s,practice);
            if(Math.min(left,right)<10*s&&w/1320f<fit-.01f){
                s=w/1320f;
                left=bar(w/12,w*36/100,s,practice);right=bar(w*64/100,w-w/12,s,practice);
            }
            if(Math.min(left,right)<10*s)return null;
            // The orange round banner can resemble a red marker while both
            // characters and their keys are still frozen.
            int orange=0;
            for(int y=h*2/5;y<h*3/5;y+=3)for(int x=w*3/8;x<w*5/8;x+=3){
                int c=p[y*w+x];
                if(red(c)>217&&red(c)-green(c)>65&&green(c)-blue(c)>37)orange++;
            }
            if(orange>h*w/1250)return null;
            findPunch(tracker.punch);
            if(punch==null&&tracker.punch!=null){
                tracker.reset();findPunch(null);
            }
            ArrayList<Key> keys=punch==null?null:keys(tracker.keys);
            if(keys!=null&&tracker.keys!=null&&(keys.size()<3||!layout(keys)))keys=keys(null);
            if(keys!=null&&Math.abs(size-s)>.12f*s)calibrate(keys);
            if(punch==null||!layout(keys)){
                punch=null;
                size=s;
                keys=keys(null);
                if(keys.size()>=3)weapon(keys);
                // Practice has independently verified top controls. A fire
                // effect may hide the entire ultimate and both normal skills.
                if(practice&&punch==null)practiceWeapon(keys);
                if(punch==null||punch.y<h*.5f+105*size)return null;
            }
            Point stick=stick(tracker.stick),sub=null,wood=null;
            if(stick==null&&tracker.stick!=null)stick=stick(null);
            if(stick==null)stick=paleStick();
            ArrayList<Point> skills=new ArrayList<>();
            if(keys.size()<3&&!practice)return null;
            tracker.punch=punch;tracker.stick=stick;
            tracker.keys=new Point[keys.size()];
            for(int n=0;n<keys.size();n++)tracker.keys[n]=keys.get(n).center;
            tracker.age++;
            for(Key k:keys){
                if(wood==null&&Math.abs((punch.x-k.center.x)/size-233)<22
                        &&Math.abs((k.center.y-punch.y)/size-43)<19)wood=k.center;
                if(substitution(k)){if(sub==null)sub=k.center;continue;}
                if(ordinaryPosition((punch.x-k.center.x)/size,(k.center.y-punch.y)/size)&&ready(k))skills.add(k.center);
            }
            skills.sort(Comparator.comparingInt(a->a.y));
            if(skills.size()>2)return null;
            if(tracker.mask==null||tracker.mask.length!=w*h)tracker.mask=new byte[w*h];
            byte[] mask=tracker.mask;
            DuelMarker.fillMask(p,w,h,mask);
            for(Key k:keys){
                Point a=k.center;
                int radius=Math.round(41*k.s);
                for(int y=a.y-radius;y<=a.y+radius;y++)
                    java.util.Arrays.fill(mask,y*w+a.x-radius,y*w+a.x+radius,(byte)0);
            }
            // A lit ultimate can lose its black rim and disappear from keys.
            // Its red halo otherwise looks like an enemy high on the right.
            int ux=punch.x+Math.round(8*size),uy=punch.y-Math.round(136*size),ur=Math.round(53*size);
            for(int y=Math.max(0,uy-ur);y<=Math.min(h-1,uy+ur);y++)
                java.util.Arrays.fill(mask,y*w+Math.max(0,ux-ur),y*w+Math.min(w,ux+ur+1),(byte)0);
            // The ordinary icons can also glow red and lose their bezel.
            for(int row:new int[]{-76,42}){
                int cx=punch.x-Math.round((row<0?103:115)*size),cy=punch.y+Math.round(row*size);
                int radius=Math.round(45*size);
                for(int y=Math.max(0,cy-radius);y<Math.min(h,cy+radius);y++)
                    java.util.Arrays.fill(mask,y*w+Math.max(0,cx-radius),y*w+Math.min(w,cx+radius),(byte)0);
            }
            long digits=combo(s);
            DuelMarker.BlueArc arc=digits==0?null:new DuelMarker.BlueArc();
            Point self=DuelMarker.locate(true,p,mask,w,h,s,arc);
            if(self==null)self=DuelMarker.trackBlue(mask,w,h,s,tracker.previousSelf);
            Point enemy=DuelMarker.locate(false,p,mask,w,h,s,null,self);
            if(self==null)self=DuelMarker.overlap(true,mask,w,h,s,enemy);
            else if(enemy==null)enemy=DuelMarker.overlap(false,mask,w,h,s,self);
            if(self==null)self=DuelMarker.crescent(mask,w,h,s,enemy);
            if(enemy==null&&self!=null)enemy=DuelMarker.underKeys(p,w,h,s,punch,size,self);
            if(self==null&&enemy==null&&wood!=null){
                // Reacquire after a fully covered frame. Accept this local
                // search only if independent segments of BOTH rims survive.
                Point window=new Point(wood.x-Math.round(52*s),wood.y-Math.round(14*s));
                Point blue=DuelMarker.trackBlue(mask,w,h,s,window);
                enemy=DuelMarker.besideSub(p,w,h,s,wood,blue);
                if(enemy!=null)self=blue;
            }else if(enemy==null)enemy=DuelMarker.besideSub(p,w,h,s,wood,self);
            Point partial=null;
            if(arc!=null){
                if(self==null&&enemy!=null)partial=arc.verify(mask,w,h,s);
                else if(self!=null&&enemy==null)partial=DuelMarker.wallArc(p,w,h,s,punch,size);
            }
            Point actor=self!=null?self:tracker.previousSelf;
            int flash=flashColumns(actor,s);
            Point summon=support(true),scroll=support(false);
            if(scroll!=null&&summon!=null&&(Math.abs(scroll.x-summon.x)>13*size
                    ||scroll.y-summon.y<83*size||scroll.y-summon.y>117*size))scroll=null;
            float air=self==null?0:(float)DuelPose.score(DuelPose.selfFeatures(p,w,h,s,self),DuelSelfWeights.AIR);
            int stock=practice||wood==null?-1:reserve(wood,(punch.x-wood.x)/233f);
            Cues cues=new Cues(summon,scroll,damage(actor,s,false),flash>=7,Math.min(1f,flash/12f),air,stock,
                    trail(self,enemy,s),flashColumns(enemy,s),effect(self,enemy!=null?enemy:tracker.previousEnemy,s),partial,redFlare(self!=null?self:tracker.flareOrigin,s),
                    damage(self!=null?self:tracker.damageOrigin,s,true));
            boolean wide=prone(enemy,self,s);
            return new DuelHud(punch,stick,sub,skills.toArray(new Point[0]),
                    self,enemy,left,right,s,wide,charges(-1,s,practice),charges(1,s,practice),digits,size,
                    face(-1,true,s),face(-1,false,s),face(1,practice,s),cues,DuelPose.classify(p,w,h,s,enemy,self,wide));
        }
    }
}
