package cn.local.squadpilot;

import java.io.*;
import java.util.ArrayList;
import java.util.Base64;

/**
 * Neural action prior plus per-fighter online contextual bandit.
 * The combat controller alone decides which actions are legal. Training
 * starts on gesture completion and uses feedback from subsequent frames.
 */
final class DuelPolicy {
    static final int PUNCH=0, UPPER=1, LOWER=2, SCROLL=3, SUMMON=4, MOVE=5, EVADE=6, HOLD=7, CHASE=8;
    private static final int FEATURES=15, MAX_PROFILES=32, VERSION=161;
    private static final class Profile {
        final long face;
        final float[] weights=new float[7*FEATURES];
        int samples;
        float interval=610;
        Profile(long face){this.face=face;}
    }
    private final ArrayList<Profile> profiles=new ArrayList<>();
    private Profile active=new Profile(0);
    private long candidate,previousHit;
    private int streak,updates;
    private int pending=-1;
    private boolean guarding;
    private long started;
    private int baseline;
    private float[] input;
    private double prediction;
    private float startGap,startOffset,desiredGap;
    private int decisions;
    int decisions(){return decisions;}

    boolean changing(){return active.face!=0&&streak>0;}
    boolean identify(long face){
        if(face==0||active.face!=0&&Long.bitCount(active.face^face)<=8){streak=0;return false;}
        if(active.face!=0)cancel();
        if(streak==0||Long.bitCount(candidate^face)>6){candidate=face;streak=1;return false;}
        if(++streak<(active.face==0?2:4))return false;
        streak=0;cancel();
        int best=9;
        Profile match=null;
        for(Profile p:profiles){
            int d=Long.bitCount(p.face^face);
            if(d<best){match=p;best=d;}
        }
        if(match==null){
            match=new Profile(face);
            if(profiles.size()==MAX_PROFILES)profiles.remove(0);
        }else profiles.remove(match);
        boolean changed=active.face!=0&&match!=active;
        profiles.add(match);active=match;
        return changed;
    }
    void cancel(){pending=-1;previousHit=0;}
    int samples(){return active.samples;}
    int updates(){return updates;}
    int grace(){return Math.round(Math.max(850,Math.min(1450,active.interval*1.75f)));}

    // Preserve the six original feature slots for upgrades. Holding and chasing
    // use the same feedback as their parent attack and approach respectively.
    private static int head(int action){
        return action==HOLD?PUNCH:action==CHASE?MOVE:action;
    }
    static final class Evaluation {
        final float gap,offset;
        float targetGap;
        final boolean guarding;
        final float[] features;
        final double[] values=new double[9];
        int best=-1;
        Evaluation(Profile profile,float gap,float offset,float approach,float risk,
                   boolean follow,boolean holding,boolean launch,float pause,DuelTactics.Resources resources,double link){
            this.gap=gap;this.offset=offset;this.guarding=resources.enemySub;
            float[] state=DuelTactics.state(gap,offset,approach,risk,follow,holding,launch,pause,resources);
            features=new float[]{.5f,gap<=105?1:0,gap>105&&gap<=145?1:0,gap>290?0:gap>205?1.35f:gap>145?1:0,
                    Math.min(1,offset/54),follow?1:0,approach,risk,holding?1:0,launch?1:0,
                    gap>290?1.3f:0,state[8],state[9],state[10],state[11]};
            double[] logits=DuelTactics.evaluate(state);
            for(int action=0;action<values.length;action++){
                double z=logits[action<=UPPER?action:action-1];
                // A recent hit is stronger evidence for continuing a press
                // than for starting a new one. The link model uses real logs.
                if(follow&&(action==HOLD||action==PUNCH))z+=(link-.4)*(action==HOLD?3:2);
                double residual=0;
                for(int i=0;i<FEATURES;i++)residual+=profile.weights[head(action)*FEATURES+i]*features[i];
                // A few early successes should not permanently lock out the other actions.
                z+=Math.max(-2.5,Math.min(2.5,residual));
                values[action]=1/(1+Math.exp(-z));
            }
        }
        void allow(int action){
            if(best<0||values[action]>values[best])best=action;
        }
    }
    Evaluation rank(float gap,float offset,float approach,float risk,boolean follow,boolean holding,
                    boolean launch,float pause){
        return rank(gap,offset,approach,risk,follow,holding,launch,pause,DuelTactics.Resources.FULL,.4);
    }
    Evaluation rank(float gap,float offset,float approach,float risk,boolean follow,boolean holding,
                    boolean launch,float pause,DuelTactics.Resources resources,double link){
        decisions++;
        return new Evaluation(active,gap,offset,approach,risk,follow,holding,launch,pause,resources,link);
    }
    private Evaluation neutral(float gap,float offset,boolean follow){
        return new Evaluation(active,gap,offset,0,.2f,follow,false,false,0,DuelTactics.Resources.FULL,.4);
    }
    double score(int action,float gap,float offset,boolean follow){
        return neutral(gap,offset,follow).values[action];
    }
    // Compare aligned positions with the same per-fighter heads used to
    // choose attacks. Prefer more room when predicted returns are close.
    float castingGap(boolean upper,boolean lower,float risk,DuelTactics.Resources resources){
        if(!upper&&!lower)return 0;
        double best=Double.NEGATIVE_INFINITY;
        float distance=0;
        for(int gap=180;gap<=390;gap+=30){
            Evaluation e=new Evaluation(active,gap,10,0,risk,false,false,false,0,resources,.4);
            double skill=Math.max(upper?e.values[UPPER]:0,lower?e.values[LOWER]:0);
            double value=skill+.0004*gap;
            if(value>best){best=value;distance=gap;}
        }
        return distance;
    }
    void begin(long now,int action,float gap,float offset,boolean follow,int enemyHp){
        begin(now,action,neutral(gap,offset,follow),enemyHp);
    }
    void begin(long now,int action,Evaluation e,int enemyHp){
        if(action<0||action==HOLD||e==null||changing())return;
        // Preserve delayed damage credit when a fighter moves during a skill.
        if(!e.guarding&&head(action)>=MOVE&&pending>=0&&pending<MOVE&&now-started<1350)return;
        if(guarding&&pending==SUMMON&&head(action)>=MOVE&&now-started<900)return;
        if(action==PUNCH&&(pending==UPPER||pending==LOWER)&&now-started<650)return;
        guarding=e.guarding;
        pending=head(action);started=now;baseline=enemyHp;
        startGap=e.gap;startOffset=e.offset;
        desiredGap=action==MOVE?e.targetGap:0;
        input=e.features;prediction=e.values[action];
        previousHit=0;
    }
    void cancelAttack(){if(!guarding)cancel();}
    void observe(long now,int hp,float scale,boolean hit,boolean hurt,boolean visible,boolean punching){
        observe(now,hp,scale,hit,hurt,visible,punching,0,0);
    }
    void observe(long now,int hp,float scale,boolean hit,boolean hurt,boolean visible,boolean punching,
                 float gap,float offset){
        if(hit&&punching){
            long dt=now-previousHit;
            if(previousHit>0&&dt>=240&&dt<=1350)
                active.interval+=.22f*(dt-active.interval);
            previousHit=now;
        }
        if(pending<0)return;
        long age=now-started;
        if(age>2000||hp>baseline+8*scale){pending=-1;return;}
        if(guarding&&pending==SUMMON){
            if(hurt)learn(0);
            else if(age>=850&&visible)learn(1);
            return;
        }
        if(pending>=MOVE){
            if(hurt){learn(0);return;}
            if(!visible||age<220)return;
            float gain=pending==EVADE?gap-startGap+2*(offset-startOffset)
                    :Math.abs(startGap-desiredGap)-Math.abs(gap-desiredGap)+2*(startOffset-offset);
            learn(Math.max(.05,Math.min(.95,.4+gain/155)));
            return;
        }
        boolean dealt=hit||baseline-hp>=3.5f*scale;
        if(!dealt&&!hurt&&(!visible||age<(pending==PUNCH?1150:1350)))return;
        // A trade receives partial credit. Do not turn missing HUD frames,
        // superseded actions or a protected recovery into negative examples.
        learn(dealt?(hurt?.35:1):0);
    }
    private void learn(double reward){
        for(int i=0;i<FEATURES;i++){
            int j=pending*FEATURES+i;
            double v=active.weights[j]*.995+(pending>=MOVE?.21:.55)*(reward-prediction)*input[i];
            active.weights[j]=(float)Math.max(-2.5,Math.min(2.5,v));
        }
        active.samples++;updates++;pending=-1;
    }

    // Bounded numeric state only. No screenshots or game/user identifiers.
    String save(){
        var bytes=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(bytes)){
            out.writeByte(VERSION);out.writeByte(profiles.size());
            for(Profile p:profiles){
                out.writeLong(p.face);out.writeInt(p.samples);out.writeFloat(p.interval);
                for(float weight:p.weights)out.writeFloat(weight);
            }
        }catch(IOException impossible){throw new AssertionError(impossible);}
        return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }
    static DuelPolicy load(String data){
        DuelPolicy policy=new DuelPolicy();
        if(data==null||data.isEmpty()||data.length()>19000)return policy;
        try(var in=new DataInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(data)))){
            int n=in.readUnsignedByte();
            int stride=n==VERSION?FEATURES:n==156?10:6;
            if(stride!=6)n=in.readUnsignedByte();
            if(n>MAX_PROFILES)return policy;
            for(int i=0;i<n;i++){
                Profile p=new Profile(in.readLong());
                p.samples=in.readInt();p.interval=in.readFloat();
                if(p.samples<0||!(p.interval>=240&&p.interval<=1350))return new DuelPolicy();
                for(int j=0;j<(stride==6?18:7*stride);j++){
                    int index=j/stride*FEATURES+j%stride;
                    p.weights[index]=in.readFloat();
                    if(!(Math.abs(p.weights[index])<=2.5))return new DuelPolicy();
                }
                policy.profiles.add(p);
            }
            if(in.read()!=-1)return new DuelPolicy();
        }catch(IOException|IllegalArgumentException ignored){return new DuelPolicy();}
        return policy;
    }
}
