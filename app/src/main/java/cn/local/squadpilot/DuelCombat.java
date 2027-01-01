package cn.local.squadpilot;

import cn.local.squadpilot.DuelHud.Point;

/** Openers require both markers. Confirmed hits can bridge short visual gaps. */
final class DuelCombat {
    enum Action { WAIT, SEARCH, APPROACH, MOVE, TURN, CHASE, AIR_CHASE, RETREAT, PUNCH, HOLD, SKILL, SCROLL, SUMMON, SUBSTITUTE }
    static final class Command {
        final Action action;
        final Point at,end;
        final int duration;
        private final boolean continuous;
        final Command follow;
        Point aimFrom,aimTo;
        Command(Action action,Point at,Point end,int duration){
            this(action,at,end,duration,null);
        }
        private Command(Action action,Point at,Point end,int duration,Command follow){
            this.action=action;this.at=at;this.end=end;this.follow=follow;
            continuous=duration==CONTINUOUS;
            this.duration=continuous?PRESS_SLICE:duration;
        }
        Command intoPunch(Point punch){
            return new Command(action,at,end,duration,new Command(Action.PUNCH,punch,null,PRESS_SLICE));
        }
        boolean keepMoving(){return continuous;}
        boolean validTarget(DuelHud hud){
            return switch(action){
                case SKILL -> hud.ordinary(at);
                case SCROLL, SUMMON -> hud.support(at,action==Action.SUMMON);
                case SUBSTITUTE -> at!=null&&at==hud.substitute;
                case PUNCH -> at==hud.punch;
                default -> true;
            };
        }
    }
    private static final Command WAIT=new Command(Action.WAIT,null,null,0);
    // Estimates in milliseconds, not readings of a game timer.
    // A slice leaves the pointer down until the next observation. Returning
    // early lets the next capture start on time even on slower phones.
    private static final int RISE_GUARD=1650, SUB_RETRY=1350, PRESS_SLICE=76, CONTINUOUS=-1;
    private final boolean practice;
    final DuelPolicy policy;
    private final DuelRisk forecast=new DuelRisk();
    private final DuelState state=new DuelState();
    private DuelPolicy.Evaluation evaluation,afterStep;
    private float risk;
    private long scrollAt=-30000,summonAt=-30000,escapeUntil,threatUntil,enemySubUntil;
    private int summonsUsed;
    private boolean guarded;
    private long lastAir=-5000,walkUntil;
    private Command walking;
    private boolean rising,effectWalk,diagonal;
    private int dodgeY;
    private boolean timedExit;
    private long enemySubReadyAt,exitPendingUntil;
    private Command walk(long now,DuelHud hud,double x,double y,boolean recovery){
        rising=recovery;
        effectWalk=!recovery&&!warningSource.equals("dash");
        diagonal=false;
        timedExit=warningSource.equals("subtimer");
        if(!recovery)dodgeY=hud.self==null?0:hud.self.y;
        walkUntil=now+(recovery?850:980);
        walking=move(Action.RETREAT,hud,x,y,CONTINUOUS);
        return walking;
    }

    private int protectionStep;
    private Command guardMove;
    private long guardRunStart=-1,guardSeenAt=-5000,guardSampleAt;
    private float guardInitialGap;
    private int guardLane,guardInside;
    private boolean guardTurning;
    private String castReason="normal";
    private String warningSource="none";
    private long trailAt=-5000,dodgeAt=-5000;
    private int trailX=-1,trailDir;
    // Observable repeat intervals by effect family, not internal skill cooldowns.
    static final class Timing {
        long last=-1,period;
        void reset(){last=-1;period=0;}
        void seen(long now){
            long dt=now-last;
            if(last>=0&&dt<2600)return;
            if(last>=0&&dt>=3500&&dt<=19500)
                period=period==0?dt:(period*2+dt)/3;
            else period=0;
            last=now;
        }
        long remaining(long now){return period==0?-1:Math.max(0,last+period-now);}
        boolean near(long now){return period!=0&&now>=last+period-950&&now<=last+period+1800;}
    }
    private final Timing ranged=new Timing(),rushClock=new Timing();
    private int priorFlash=-1;
    private long flashAt;
    private int flashSide;
    private DuelHud.Effect priorEffect=DuelHud.Effect.NONE;
    private Point effectEnemy;
    // Track the last visible floor marker separately from the paired samples
    // used for attack range and speed. A grab can hide either ring first.
    private Point lastRing;
    private long ringUntil,ringSeenAt;
    private boolean usedBlueArc;
    private boolean reachedRing;
    private static final int RING_MEMORY_MS=1250;

    private boolean incoming(long now,DuelHud hud,float dx){
        int x=hud.cues.trailX,dir=dx>0?1:-1;
        boolean fresh=trailX<0&&trailDir==dir&&now-trailAt<=420&&x>=0
                &&Math.abs(hud.enemy.x-x)<180*hud.scale&&Math.abs(dx)>=215&&Math.abs(dx)<=540
                &&Math.abs(hud.enemy.y-hud.self.y)<65*hud.scale;
        boolean approaching=x>=0&&trailX>=0&&dir==trailDir&&now-trailAt<=480
                &&(trailX-x)*dir>16*hud.scale&&Math.abs(x-hud.self.x)<475*hud.scale;
        trailAt=now;trailX=x;trailDir=dir;
        return approaching||fresh;
    }
    // Keep only the opponent meter and recent attack time across brief HUD loss.
    // A missing frame still cancels all offensive movement and attack tracking.
    private long pressureAt=-5000;
    private Point meterPunch;
    private static final int METER_WINDOW=1350;
    private static final int PRESSURE_WINDOW=2100;
    boolean protecting(long now){return now<enemySubUntil;}
    private boolean summonLatched;
    private Point lastScroll;
    private long scrollSeenAt=-5000;
    private int emptySkillFrames;
    private double link;
    int summonsLeft(){return practice?3:Math.max(0,3-summonsUsed);}
    boolean counterPending(long now){return now-lastSub<=1150&&skillAt<lastSub;}
    int skillDistance(){return Math.round(Math.abs(lastDx));}
    String punchNote(){
        if(castReason.equals("combo"))return "连击命中 · 接普攻";
        if(castReason.equals("contactLink"))return "技能后 · 贴身接普攻";
        if(castReason.equals("counter"))return "反击命中 · 接普攻";
        if(castReason.equals("juggle"))return "浮空 · 接普攻";
        if(castReason.equals("landing"))return "落点 · 接普攻";
        return castReason.equals("follow")?"技能命中 · 接普攻":"近身 · 长按普攻";
    }
    String summonNote(){
        return (evaluation!=null&&evaluation.guarding?"替身防守":"技能空档")+" · 通灵"
                +(practice?"":" · 余 "+Math.max(0,summonsLeft()-1));
    }
    private boolean freshDamage,redTick;
    private long redAt=-5000;
    private int redHp;
    String trace(){
        String s="ownVisual="+state.ownVisual+" selfState="+state.self+" enemyHigh="+state.high(lastSeen)+" risk="+Math.round(risk*100)+" link="+Math.round(link*100)+" side="+side
                +" rangedMs="+ranged.remaining(lastSeen)+" rushMs="+rushClock.remaining(lastSeen)+" cast="+castReason+" guardStep="+protectionStep+" warning="+warningSource+" trail="+trailX+" chain="+(lastSeen<chainLiveUntil)+" stock="+(practice?"practice":Integer.toString(summonsLeft()));
        if(enemySubReadyAt>0)s+=" enemySubMs="+Math.max(0,enemySubReadyAt-lastSeen);
        if(evaluation==null||evaluation.best<0)return s;
        return s+" choice="+evaluation.best+" value="+Math.round(evaluation.values[evaluation.best]*100);
    }
    String retreatNote(long now){
        if(state.self==DuelState.Self.HIT)return "我方受击 · 拉开距离";
        if(walking!=null&&timedExit)return "对手替身计时到 · 撤离";
        if(walking!=null)return rising?"起身保护 · 持续走位":"预判闪避 · 持续走位";
        if(now==dodgeAt)return warningSource.equals("timed")?"预判技能 · 侧移":warningSource.equals("onset")?"对手起手 · 侧移":"技能来袭 · 侧移";
        if(now<avoidUntil)return guardTurning?"对手保护 · 脱离墙角":"对手保护 · 拉开距离";
        if(now<escapeUntil)return "替身后 · 拉开距离";
        return now<threatUntil||now<hurtUntil?"躲开持续攻击":"AI · 侧移避让";
    }
    private Point lastPunch,lastStick,pressed,lastEnemy,origin,lastSelf,stableStick;
    private final long[] usedAt={-5000,-5000,-5000};
    private long skillSeen=-5000;
    private Point[] previousSkills=new Point[0];
    private int lastHp,priorHp,side,heading=1,enemyHp,charges=-1,readyFrames,priorTarget;
    // heading tracks the target. facing tracks the direction actually sent.
    private int facing;
    private long opener=-5000;
    private boolean orient,extendedWithoutSelf;
    private float lastDx,lastDy;
    // Initial horizontal travel per ms, estimated from completed practice
    // moves. Refine it with observed approaches for the current fighter.
    private float closingSpeed=.60f,stepGap;
    private int stepDuration,stepHeading;
    private long stepAt=-5000;
    private long lastSeen,enemyAt=-5000,lastSub=-15000,hurtUntil,avoidUntil;
    static final int LANDING_MS=580;
    private int retrySlot=-1,litFrames,darkFrames;
    private long counterCast=-5000,counterDamageAt=-5000;
    private int counterHp,counterTarget;
    private boolean repeatedCounter;
    private static Command counterSkill(Point key){return new Command(Action.SKILL,key,null,120);}
    private long skillAt=-5000,attackAt=-5000,punchAt=-5000,chainAt,hitAt=-5000,chargeAt;
    private long skillDamageAt=-5000;
    private boolean ordinaryPending(long now){
        return skillAt>punchAt&&skillAt>lastSub&&now-skillAt<1500
                &&(skillAt==usedAt[DuelPolicy.UPPER]||skillAt==usedAt[DuelPolicy.LOWER]);
    }
    private long counter,moveAt=-5000,selfAt=-5000,chaseAt=-5000,stickAt=-5000;
    private long steeredAt=-5000,airCorrectionAt=-5000;
    private long searchStart=-1,comboAt=-5000;
    private long comboLossAt=-5000,comboUntil;
    private int comboBaseline;
    // A summon can land seconds after the gesture. Slower captures can
    // combine several hits into one bar drop between two different counters.
    // A static number or a flickering health bar alone cannot start a combo.
    private boolean liveCombo(long now,DuelHud hud,int target,boolean progress,boolean interrupted){
        if(interrupted||target<=0||hud.down){
            comboLossAt=-5000;comboUntil=0;
            return false;
        }
        int loss=enemyHp-target;
        if(hud.combo!=0&&now-comboAt<=450&&loss>=1.8f*hud.scale&&loss<55*hud.scale){
            // Repeatedly oscillating between two bar lengths is not a series of hits.
            boolean consecutive=now-comboLossAt<=750||now<comboUntil;
            if(!consecutive)comboBaseline=enemyHp;
            boolean changed=progress&&counter!=0&&now-lastSeen<=500;
            int required=now<comboUntil?2:changed?3:4;
            if((consecutive||changed)&&comboBaseline-target>=Math.round(required*hud.scale)
                    &&(changed||consecutive&&now-comboAt<=220)){
                comboUntil=now+1200;
                comboBaseline=target;
            }
            comboLossAt=now;
        }
        return now<comboUntil;
    }
    private long opponentFace,opponentCandidate;
    private int opponentStreak,sideVote,sideStreak;
    private boolean downLatched;
    private long lastLoss=-5000,chainLiveUntil,guardStarted=-5000;
    private String waitNote;
    String waitNote(){return state.self==DuelState.Self.HIT?"我方受击 · 等待恢复":waitNote;}
    private int searchHeading,searchOriginX;
    private boolean searchBlocked;
    private boolean searchPaused;
    private long pausedAt;
    DuelCombat(){this(false);}
    DuelCombat(boolean practice){this(practice,new DuelPolicy());}
    DuelCombat(boolean practice,DuelPolicy policy){
        this.practice=practice;this.policy=policy;
        // The training dummy's bar stays on the right, even if practice
        // starts with our fighter standing on the other side.
        if(practice)side=-1;
    }
    private static Command tap(Action a,Point p){return new Command(a,p,null,72);}
    private Command hold(){return new Command(Action.HOLD,pressed,null,PRESS_SLICE);}
    private void lift(){pressed=null;}
    // A candidate may be dropped when its frame is stale. Only an Android
    // gesture completion can consume a local retry interval.
    void completed(long now,Command sent){
        if(sent.action==Action.RETREAT){
            retreatAt=now;
            sidestepped=true;
        }
        if(sent.action==Action.PUNCH||sent.action==Action.HOLD||sent.action==Action.SKILL||
                sent.action==Action.SCROLL||sent.action==Action.SUMMON)pressureAt=now;
        if(sent==guardMove&&guardRunStart<0){
            protectionStep++;
            guardRunStart=now-sent.duration;
        }
        if(sent.action!=Action.HOLD)lift();
        stepAt=-5000;
        if(sent.action==Action.MOVE&&!sent.keepMoving()&&sent.follow==null
                &&Math.abs(lastDy)<=32&&Math.abs(lastDx)>165
                &&Math.abs(sent.end.y-sent.at.y)<20){
            stepGap=Math.abs(lastDx);
            stepHeading=lastDx>0?1:-1;
            stepDuration=sent.duration;
            stepAt=now;
        }
        if(sent.end!=null){
            steeredAt=now;
            int horizontal=sent.end.x-sent.at.x;
            if(Math.abs(horizontal)>.3*sent.at.distance(sent.end)){
                facing=Integer.signum(horizontal);
                orient=false;opener=-5000;
            }
        }
        if(sent.action==Action.PUNCH||sent.action==Action.SKILL||sent.action==Action.SCROLL||sent.action==Action.SUMMON){
            if(facing==0)facing=heading;
            opener=now-sent.duration;
            int kind=switch(sent.action){
                case PUNCH -> DuelPolicy.PUNCH;
                case SCROLL -> DuelPolicy.SCROLL;
                case SUMMON -> DuelPolicy.SUMMON;
                default -> skillSlot(sent.at);
            };
            // A buffered punch is evaluated at the projected contact range.
            // Only the service's completion of the second gesture earns credit.
            var context=sent.action==Action.PUNCH&&afterStep!=null?afterStep:evaluation;
            if(context!=null)policy.begin(now-sent.duration,kind,context,enemyHp);
            else policy.begin(now-sent.duration,kind,Math.abs(lastDx),Math.abs(lastDy),
                        lastSeen-hitAt<policy.grace(),enemyHp);
        }else if(evaluation!=null&&(sent.action==Action.MOVE||sent.action==Action.CHASE||sent.action==Action.RETREAT)){
            policy.begin(now-sent.duration,evaluation.best,evaluation,enemyHp);
        }
        if(now<enemySubUntil&&(sent.action==Action.SUMMON||sent.action==Action.SCROLL))guarded=true;
        origin=sent.keepMoving()?sent.at:null;
        if(origin!=null)moveAt=now;
        switch(sent.action){
            case SKILL -> {
                if(counterPending(now)||retrySlot==skillSlot(sent.at)&&now-counterCast<=1150&&!repeatedCounter){
                    repeatedCounter=!counterPending(now);
                    retrySlot=skillSlot(sent.at);
                    litFrames=darkFrames=0;
                    counterCast=now;
                    counterHp=lastHp;counterTarget=enemyHp;
                    counterDamageAt=-5000;
                }else retrySlot=-1;
                if(counterPending(now)){escapeUntil=threatUntil=0;orient=false;}
                state.cast(now,sent.at);
                attackAt=skillAt=usedAt[skillSlot(sent.at)]=now;
            }
            case SCROLL -> attackAt=skillAt=scrollAt=now;
            case SUMMON -> {
                attackAt=skillAt=summonAt=now;summonLatched=true;
                if(!practice)summonsUsed++;
            }
            case PUNCH -> {
                pressed=sent.at;chainAt=now-sent.duration;
                attackAt=punchAt=now;
            }
            case HOLD -> attackAt=punchAt=now;
            case AIR_CHASE -> airCorrectionAt=now;
            case CHASE -> {
                extendedWithoutSelf=chaseAt>=selfAt;
                chaseAt=now;
            }
            case SEARCH -> {
                if(searchStart<0){
                    searchPaused=searchBlocked=false;
                    searchOriginX=lastSelf==null?-1:lastSelf.x;
                    searchStart=now-sent.duration;
                    searchHeading=Integer.signum(sent.end.x-sent.at.x);
                }
            }
            case SUBSTITUTE -> {
                comboUntil=0;comboLossAt=-5000;
                retrySlot=-1;repeatedCounter=false;
                lastSub=now;readyFrames=0;hurtUntil=0;priorHp=0;
                escapeUntil=now+1100;attackAt=enemyAt=-5000;
                policy.cancel();state.clearCast();state.resetSelf();lastAir=-5000;lastRing=null;
                facing=0;orient=true;opener=hitAt=-5000;lastSelf=lastEnemy=null;
            }
            default -> {}
        }
    }
    private Command move(Action a,DuelHud hud,double dx,double dy,int duration){
        double factor=DuelHud.STICK_TRAVEL*hud.scale/Math.max(1,Math.hypot(dx,dy));
        Point base=origin!=null?origin:stableStick!=null?stableStick:hud.stick;
        return new Command(a,base,new Point(base.x+(int)Math.round(dx*factor),
                base.y+(int)Math.round(dy*factor)),duration);
    }
    private int skillSlot(Point key){return key.y<lastPunch.y?DuelPolicy.UPPER:DuelPolicy.LOWER;}
    private Point readySkill(long now,DuelHud hud,Point[] prior,int slot){
        for(Point p:hud.skills){
            if(!hud.ordinary(p)||skillSlot(p)!=slot)continue;
            if(now-usedAt[slot]<2800)continue;
            for(Point old:prior)if(p.distance(old)<=12*hud.scale)return p;
        }
        return null;
    }
    private DuelTactics.Resources resources(long now,DuelHud hud,boolean stable){
        int own=side<0?hud.leftCharges:side>0?hud.rightCharges:-1;
        boolean usable=false;
        for(Point p:hud.skills)if(hud.ordinary(p)){
            skillSeen=now;
            if(now-usedAt[skillSlot(p)]>=1250)usable=true;
        }
        emptySkillFrames=usable?0:stable?Math.min(2,emptySkillFrames+1):1;
        // A one-frame occlusion is not evidence that both skills are spent.
        return new DuelTactics.Resources(hud.substitute==null||own==0,now-skillSeen>480,
                now<enemySubUntil,summonsLeft());
    }
    // Project just the opponent's measured movement. Closing the distance
    // ourselves must not consume a scroll when an ordinary skill is ready.
    private boolean rushingIntoReach(long now,DuelHud hud,float dx){
        long dt=now-enemyAt;
        if(lastEnemy==null||lastSelf==null||dt<50||dt>450||Math.abs(dx)>225
                ||Math.abs(hud.enemy.y-hud.self.y)>52*hud.scale)return false;
        float closing=Math.min(Math.abs(lastDx)-Math.abs(dx),
                (lastEnemy.x-hud.enemy.x)*Math.signum(lastDx)/hud.scale);
        return closing>=55&&closing<=325&&closing>=dt*.30f
                &&Math.abs(dx)-closing*190/dt<=165;
    }
    private boolean summonReady(long now,DuelHud hud){
        boolean lit=hud.support(hud.cues.summon,true);
        if(!lit)summonLatched=false;
        // Prefer the actual return of color. Practice can keep the icon lit.
        return lit&&summonsLeft()>0&&now-summonAt>1800&&(!summonLatched||now-summonAt>3800);
    }
    private Command protect(long now,DuelHud hud,boolean summon,DuelTactics.Resources resources){
        boolean scroll=hud.support(hud.cues.scroll,false)&&now-scrollAt>8000;
        if(!summon&&!scroll)return null;
        retrySlot=-1;
        evaluation=policy.rank(Math.abs(lastDx),Math.abs(lastDy),0,risk,false,false,false,0,resources,0);
        evaluation.allow(summon?DuelPolicy.SUMMON:DuelPolicy.SCROLL);
        if(!summon)return tap(Action.SCROLL,hud.cues.scroll);
        return new Command(Action.SUMMON,hud.cues.summon,null,112);
    }
    private int arenaWidth,idleFrames;
    private long overlapAt=-5000;
    private boolean canSidestep,sidestepped;
    private long retreatAt=-5000,missingSince=-1;
    private int recoveryPass;
    // Fallback movement and learned evasions share a budget. Actual incoming
    // effects, recovery and substitution protection use their own timers.
    private boolean mayEvade(long now){return now-retreatAt>=1750;}
    private int inward(DuelHud hud){
        return inward(hud.self);
    }
    private int inward(Point self){
        return self.x<arenaWidth*.29f?1:self.x>arenaWidth*.71f?-1:0;
    }
    private void stopGuardMove(){
        guardMove=null;guardRunStart=-1;guardSeenAt=-5000;guardLane=0;guardInside=0;guardTurning=false;
    }
    // Keep one pointer down through protection. Refresh its direction on each capture.
    private Command separate(long now,DuelHud hud,boolean joystick,boolean paired,boolean down){
        waitNote="对手保护 · 定位摇杆";
        if(!joystick)return WAIT;
        boolean running=guardRunStart>=0&&origin!=null;
        Point base=origin!=null?origin:stableStick;
        Point me=hud.self!=null?hud.self:now-selfAt<=420?lastSelf:null;
        Point foe=hud.enemy!=null?hud.enemy:down&&now-enemyAt<=360?lastEnemy:null;
        if(!paired){
            if(running&&now-guardSeenAt<=300)return guardMove;
            // After a teleport or prolonged occlusion the old horizontal
            // direction may point at the opponent. Stay off their lane.
            if(now<enemySubUntil||me==null||foe==null||hud.self==null&&hud.enemy==null){
                Point actor=me!=null?me:hud.enemy;
                if(guardLane==0)guardLane=actor==null||actor.y>=base.y?-1:1;
                if(hud.self!=null&&guardLane*(hud.self.y-base.y)>76*hud.scale)guardLane=-guardLane;
                return guardMove=move(Action.RETREAT,hud,0,guardLane,CONTINUOUS);
            }
        }
        float dx=(foe.x-me.x)/hud.scale,dy=(foe.y-me.y)/hud.scale;
        float gap=Math.abs(dx),offset=Math.abs(dy);
        float lane=(me.y-base.y)/hud.scale;
        if(!running||guardSeenAt<0){
            guardInitialGap=gap;guardSampleAt=now;
            guardLane=Math.abs(dy)>15?(dy>0?-1:1):lane>=0?-1:1;
        }
        guardSeenAt=now;
        int away=dx==0?-heading:dx>0?-1:1;
        int inside=me.x<arenaWidth*.325f?1:me.x>arenaWidth*.675f?-1:0;
        if(guardInside!=0&&inside==0&&gap>180){
            guardInside=0;guardTurning=false;
        }
        // Try to back up first. A position near the edge alone does not
        // establish a wall. Switch lanes only when the gap fails to grow.
        boolean sample=running&&now-guardSampleAt>=240;
        boolean stalled=sample&&gap<guardInitialGap+45;
        if(sample){guardInitialGap=gap;guardSampleAt=now;}
        // Keep the chosen wall through camera jitter until this push ends.
        if(guardInside==0&&inside*away<0&&(stalled||me.x<arenaWidth*.20f||me.x>arenaWidth*.80f))
            guardInside=inside;
        if(guardInside!=0){
            if(away==guardInside||offset>=80&&gap<275)guardTurning=true;
            else if(!guardTurning&&guardLane*lane>70&&offset<80)guardLane=-guardLane;
            // If the opponent follows into the new lane, stop closing on them.
            away=guardTurning&&(offset>=55&&gap<275||dx*guardInside<=0)?guardInside:0;
            if(away==0&&guardLane*lane>78)guardLane=-guardLane;
        }
        double y=guardLane*(away==0?1:offset>=80?.25:.65);
        return guardMove=move(Action.RETREAT,hud,away,y,CONTINUOUS);
    }
    private Command evade(DuelHud hud,boolean joystick,float dx,float dy){
        if(!joystick||Math.abs(dx)>355||Math.abs(dy)>115)return WAIT;
        // Dodge across the lane. At the edge of the floor turn back inwards.
        float lane=(hud.self.y-(stableStick!=null?stableStick:hud.stick).y)/hud.scale;
        double vertical=lane>55?-1:lane< -55?1:dy>0?-1:1;
        int inside=inward(hud);
        if(inside!=0&&(-heading!=inside||Math.abs(dx)<55)){
            // Leave the attack lane before running back towards centre.
            double horizontal=Math.abs(dy)>42||Math.abs(dx)<65?.85:.28;
            return move(Action.RETREAT,hud,inside*horizontal,vertical,255);
        }
        return move(Action.RETREAT,hud,-heading,vertical,235);
    }
    private Command turn(DuelHud hud,float dx,float dy){
        // Short deflection to avoid crossing the opponent a second time.
        float horizontal=Math.abs(dx)<20?heading:Math.signum(dx);
        double vertical=Math.abs(dy)>24?Math.copySign(.75,dy):0;
        return move(Action.TURN,hud,horizontal,vertical,Math.abs(dx)<85?86:108);
    }
    private Command approachRing(long now,DuelHud hud,boolean joystick){
        float dx=(lastRing.x-hud.self.x)/hud.scale,dy=(lastRing.y-hud.self.y)/hud.scale;
        lastSelf=hud.self;selfAt=now;
        if(Math.abs(dx)<=90&&Math.abs(dy)<=35){
            reachedRing=true;
            ringUntil=Math.min(ringUntil,now+260);
        }
        if(reachedRing||!joystick){
            waitNote=reachedRing?"到达消失位置 · 等待现身":"等待摇杆恢复";
            return WAIT;
        }
        // Recompute both axes on every capture, preserving the held pointer.
        return move(Action.APPROACH,hud,Math.abs(dx)<=45?0:dx,Math.abs(dy)<=22?0:dy*1.6,CONTINUOUS);
    }
    // The substitution batch clears pre-teleport positions. During the
    // counter effect the health bars may return well before either ring.
    private Command counterLink(long now,DuelHud hud,boolean joystick){
        if(counterDamageAt<counterCast||now-counterDamageAt>650||now-counterCast<230
                ||hud.cues.damage||now<hurtUntil||now<threatUntil||now<escapeUntil
                ||now<enemySubUntil||steeredAt>=counterCast)return null;
        if(punchAt>=counterCast){
            // Leave ordinary measured combos to the existing hold/chase logic.
            if(lastEnemy!=null)return null;
            if(pressed!=null&&now-chainAt<=650&&pressed.distance(hud.punch)<18*hud.scale)return hold();
            return null;
        }
        Point me=hud.self!=null?hud.self:selfAt>=counterCast&&now-selfAt<=750?lastSelf:null;
        Point foe=hud.enemy!=null?hud.enemy:enemyAt>=counterCast&&now-enemyAt<=750?lastEnemy:null;
        if(me!=null&&foe!=null){
            float dx=(foe.x-me.x)/hud.scale,dy=(foe.y-me.y)/hud.scale;
            if(Math.abs(dx)>165||Math.abs(dy)>60){
                if(!joystick||Math.abs(dx)>520||Math.abs(dy)>110)return null;
                return move(Action.CHASE,hud,Math.abs(dx)>90?dx:0,Math.abs(dy)>24?dy*1.6:0,180);
            }
        }
        castReason="counter";
        return new Command(Action.PUNCH,hud.punch,null,PRESS_SLICE);
    }
    // A new press under an effect needs actual damage from this cast and
    // a recent close pair. Check the most recent single ring for drift too.
    private boolean closeMaskedHit(long now,DuelHud hud){
        if(skillDamageAt<skillAt||now-skillDamageAt>550||now-skillAt<230
                ||lastSelf==null||lastEnemy==null||lastRing==null||orient||steeredAt>=skillAt
                ||now-selfAt>1050||now-enemyAt>1050||Math.abs(lastDx)>168||Math.abs(lastDy)>60)
            return false;
        Point me=hud.self!=null?hud.self:lastSelf;
        float dx=(lastRing.x-me.x)/hud.scale;
        return Math.abs(dx)<=168&&dx*facing>=-75&&Math.abs(lastRing.y-me.y)<=60*hud.scale;
    }
    // Preserve a real pointer through two slow captures. A surviving red
    // ring can extend startup briefly, but it cannot move out of reach.
    private boolean keepClosePress(long now,DuelHud hud){
        if(pressed==null||now-punchAt>700||pressed.distance(hud.punch)>=18*hud.scale
                ||lastSelf==null||lastEnemy==null||Math.abs(lastDx)>168||Math.abs(lastDy)>60)return false;
        boolean linked=chainAt>skillAt&&chainAt-skillAt<=1500&&hitAt>=skillAt
                &&now-hitAt<=800&&now-chainAt<=800;
        // One flash can move the detected red circle hundreds of pixels
        // while the combo counter is still advancing at the old position.
        if(linked&&now-chainAt<400&&now<chainLiveUntil&&now-enemyAt<=400
                &&hud.self==null)return true;
        boolean redClose=hud.enemy!=null&&now-selfAt<=800&&now-chainAt<=1200;
        if(!linked&&!redClose)return false;
        Point me=hud.self!=null?hud.self:lastSelf;
        Point foe=hud.enemy!=null?hud.enemy:lastRing;
        if(foe==null)return false;
        float dx=(foe.x-me.x)/hud.scale;
        return Math.abs(dx)<=175&&dx*facing>=-75&&Math.abs(foe.y-me.y)<=60*hud.scale;
    }
    // A completed move invalidates the old blue position.
    private Command followMaskedCast(long now,DuelHud hud,boolean joystick,boolean landed){
        if(!ordinaryPending(now)||now-skillAt<185||lastSelf==null||lastRing==null
                ||now-selfAt>820||now-enemyAt>820||steeredAt>=skillAt||reachedRing
                ||now<enemySubUntil||hud.cues.damage||hud.cues.effect!=DuelHud.Effect.NONE&&!landed)
            return WAIT;
        float dx=(lastRing.x-lastSelf.x)/hud.scale,dy=(lastRing.y-lastSelf.y)/hud.scale;
        float gap=Math.abs(dx),offset=Math.abs(dy);
        if(gap>535||offset>110||dx*facing< -32)return WAIT;
        if(gap<=168&&offset<=60){
            if(hud.enemy==null||!landed||now-skillAt<230||now-selfAt>680||Math.abs(lastDx)>165
                    ||Math.abs(lastDy)>54||orient)return WAIT;
            castReason="follow";
            return new Command(Action.PUNCH,hud.punch,null,PRESS_SLICE);
        }
        if(!joystick)return WAIT;
        int ms=Math.round(Math.max(100,Math.min(390,Math.max(gap-115,offset-25)/closingSpeed)));
        return move(Action.APPROACH,hud,gap>100?dx:0,offset>24?dy*1.6:0,ms);
    }
    // Height gates skills, not a close punch after a launch. Use the floor
    // markers for reach. Only an existing press can bridge a hidden target.
    private Command jugglePunch(long now,DuelHud hud,boolean paired,float dx){
        boolean holding=pressed!=null&&now-punchAt<=700&&pressed.distance(hud.punch)<18*hud.scale;
        if(!holding&&(now-skillAt<230||now-hitAt>850||now-attackAt>1800))return null;
        if(holding&&now-hitAt>1050&&now-chainAt>600)return null;
        if(!paired){
            int grace=now<chainLiveUntil&&now-hitAt<=420?850:460;
            if(!holding||lastSelf==null||lastEnemy==null||now-selfAt>grace||now-enemyAt>grace
                    ||Math.abs(lastDx)>165||Math.abs(lastDy)>54)return null;
            Point me=hud.self!=null?hud.self:lastSelf;
            Point foe=hud.enemy!=null?hud.enemy:lastEnemy;
            return Math.abs(foe.x-me.x)<=175*hud.scale&&Math.abs(foe.y-me.y)<=60*hud.scale
                    &&(foe.x-me.x)*facing>=-75*hud.scale?hold():null;
        }
        float dy=(hud.enemy.y-hud.self.y)/hud.scale;
        if(Math.abs(dx)>165||Math.abs(dy)>54||Math.abs(dx)>80&&(orient||dx*facing<0))return null;
        lastSelf=hud.self;lastEnemy=hud.enemy;selfAt=enemyAt=now;
        lastDx=dx;lastDy=dy;
        if(holding)return hold();
        castReason=hud.pose==DuelPose.State.HIGH?"juggle":"landing";
        return new Command(Action.PUNCH,hud.punch,null,PRESS_SLICE);
    }
    private static boolean skillRange(float gap,float lane){
        return gap<=245&&lane<=60||gap<=340&&lane<=54||gap<=420&&lane<=40||gap<=500&&lane<=36;
    }
    // Start chasing from the first measured pair. Only ordinary skills
    // still require a low silhouette, including during a long juggle.
    private Command catchCombo(long now,DuelHud hud,boolean joystick,float dx,boolean high,
                               Point[] prior,DuelTactics.Resources resources){
        float dy=(hud.enemy.y-hud.self.y)/hud.scale;
        float gap=Math.abs(dx),lane=Math.abs(dy);
        if(gap>690||lane>130)return null;
        // On a second measured pair, a closing vertical gap can be bridged
        // by a short diagonal stroke. Never queue a punch from an arc alone.
        boolean converging=now-selfAt<=420&&selfAt==enemyAt&&airCorrectionAt>=selfAt
                &&now-airCorrectionAt<=430&&dx*lastDx>0&&dy*lastDy>0
                &&Math.abs(lastDy)-lane>=16&&gap>=110&&gap<=200&&lane>40&&lane<=66;
        if(gap>26)heading=dx>0?1:-1;
        lastSelf=hud.self;lastEnemy=hud.enemy;selfAt=enemyAt=now;
        lastDx=dx;lastDy=dy;
        if(gap<=165&&lane<=54){
            if(gap>65&&(orient||dx*facing<0)){
                if(!joystick)return WAIT;
                return turn(hud,dx,dy).intoPunch(hud.punch);
            }
            if(pressed!=null&&now-punchAt<850&&pressed.distance(hud.punch)<18*hud.scale)return hold();
            castReason="combo";
            return new Command(Action.PUNCH,hud.punch,null,PRESS_SLICE);
        }
        // A delayed summon may land well outside punch range. Cast only on
        // a confirmed low target, with the usual range and readiness checks.
        if(gap>225&&!high&&hud.pose==DuelPose.State.VISIBLE&&skillRange(gap,lane)
                &&!orient&&facing*dx>=0&&!ordinaryPending(now)&&now-skillAt>=650
                &&!hud.cues.damage&&!hud.cues.burst){
            Point upper=readySkill(now,hud,prior,DuelPolicy.UPPER);
            Point lower=readySkill(now,hud,prior,DuelPolicy.LOWER);
            if(upper!=null||lower!=null){
                evaluation=policy.rank(gap,lane,0,risk,true,false,false,0,resources,0);
                if(upper!=null)evaluation.allow(DuelPolicy.UPPER);
                if(lower!=null)evaluation.allow(DuelPolicy.LOWER);
                castReason="combo";
                return tap(Action.SKILL,evaluation.best==DuelPolicy.UPPER?upper:lower);
            }
        }
        if(!joystick)return null;
        boolean step=(gap<=225&&lane<=40)||converging;
        int duration=step?Math.round(Math.max(95,Math.min(165,(gap-116)/closingSpeed))):CONTINUOUS;
        if(converging)duration=Math.max(duration,140);
        Command pursuit=move(Action.AIR_CHASE,hud,gap>105?dx:0,lane>22?dy*1.7:0,duration);
        return step?pursuit.intoPunch(hud.punch):pursuit;
    }
    // Only extend the same launch push when the red ring remains far away.
    private Command pursueRed(long now,DuelHud hud,boolean joystick){
        if(!joystick||lastSelf==null||lastEnemy==null||hud.enemy==null||now-selfAt>1350
                ||now-enemyAt>1900||now-hitAt>650)return null;
        float dx=(hud.enemy.x-lastSelf.x)/hud.scale,dy=(hud.enemy.y-lastSelf.y)/hud.scale;
        float shift=(hud.enemy.x-lastEnemy.x)/hud.scale;
        if(dx*heading<179||Math.abs(dx)>530||shift*heading<64||Math.abs(dy)>82
                ||Math.abs(hud.enemy.y-lastEnemy.y)>72*hud.scale)return null;
        boolean continuing=chaseAt>=selfAt;
        if(continuing&&(extendedWithoutSelf||origin==null||now-chaseAt>390||Math.abs(dx)<255))return null;
        // Keep the pointer until the next observation, even on the extension.
        // If blue is still absent on that observation, release it immediately.
        int duration=Math.abs(dx)>245?CONTINUOUS:155;
        return move(Action.CHASE,hud,dx,Math.abs(dy)>24?dy*1.5:0,duration);
    }
    Command decide(long now,DuelHud hud,int width){
        evaluation=afterStep=null;link=0;waitNote="观察战况";
        if(now-moveAt>550)origin=null;
        arenaWidth=width;
        castReason="normal";warningSource="none";canSidestep=false;
        boolean jump=hud!=null&&state.rejectJump(now,hud,lastEnemy,enemyAt,skillAt);
        if(jump)hud=hud.withoutEnemy();
        Command result=choose(now,hud,width);
        if(jump&&result.action!=Action.SUBSTITUTE&&result.action!=Action.RETREAT){
            waitNote="复核对手位置";
            result=WAIT;
        }
        // Fast paths that return HOLD must also refresh the range sample.
        if(result.action==Action.HOLD&&hud.self!=null&&hud.enemy!=null){
            lastSelf=hud.self;lastEnemy=hud.enemy;selfAt=enemyAt=now;
            lastDx=(hud.enemy.x-hud.self.x)/hud.scale;
            lastDy=(hud.enemy.y-hud.self.y)/hud.scale;
        }
        if(result.action==Action.WAIT&&canSidestep&&!sidestepped&&mayEvade(now)
                &&now>=avoidUntil&&!state.high(now)&&hud.self==null&&hud.enemy!=null&&!hud.down
                &&now-hitAt>500&&now-attackAt>380){
            if(++idleFrames>=2){
                Point base=origin!=null?origin:stableStick;
                result=move(Action.RETREAT,hud,0,hud.enemy.y>=base.y?-1:1,165);
                idleFrames=0;
            }
        }else idleFrames=0;
        // A sidestep can leave the blue ring behind the opponent indefinitely.
        // Reacquire with short alternating lateral taps, never a blind attack.
        boolean missing=result.action==Action.WAIT&&canSidestep&&hud!=null&&hud.self==null
                &&!hud.down&&!hud.cues.burst&&!hud.cues.damage&&state.self!=DuelState.Self.UNCERTAIN
                &&now>=hurtUntil&&now>=threatUntil&&now>=escapeUntil&&now>=avoidUntil
                &&!state.high(now)&&now>=enemySubUntil&&now-lastAir>1550&&now-attackAt>950
                &&now-hitAt>950&&now-skillAt>1100&&now-lastSub>1300;
        if(!missing){
            missingSince=-1;
            if(hud==null||hud.self!=null)recoveryPass=0;
        }else{
            if(missingSince<0)missingSince=now;
            if(now-missingSince>=1250&&now-retreatAt>=2800){
                int dir=hud.enemy!=null?(hud.enemy.x>width/2?-1:1):-heading;
                if((recoveryPass++&1)!=0)dir=-dir;
                result=move(Action.RETREAT,hud,dir,0,175);
                missingSince=-1;
            }
        }
        if(result.action==Action.WAIT&&hud!=null&&"观察战况".equals(waitNote)){
            if(hud.self==null&&hud.enemy==null)waitNote="定位双方脚圈";
            else if(hud.self==null)waitNote="定位我方脚圈";
            else if(hud.enemy==null)waitNote="定位对手脚圈";
            else if(hud.stick==null)waitNote="定位摇杆";
        }
        if(result!=walking)walking=null;
        if(result!=guardMove)stopGuardMove();
        // A pause or one missing blue ring must not restart a blind sweep.
        if(hud!=null&&hud.enemy!=null)searchStart=-1;
        if(result.action!=Action.HOLD)lift();
        if(result.action==Action.SKILL){
            Point base=origin!=null?origin:stableStick!=null&&now-stickAt<1500?stableStick:null;
            if(!DuelCast.prepare(now,state,hud,result,base,counterPending(now)||retrySlot>=0)){
                waitNote="复核施法条件";
                result=WAIT;
            }
        }
        if(result.end==null)origin=null;
        return result;
    }
    void dropped(){walking=null;stopGuardMove();lift();origin=null;stepAt=-5000;afterStep=null;searchStart=-1;}
    private boolean opponentChanged(long face){
        if(face==0||opponentFace!=0&&Long.bitCount(opponentFace^face)<=8){
            opponentStreak=0;return false;
        }
        if(opponentStreak==0||Long.bitCount(opponentCandidate^face)>6){
            opponentCandidate=face;opponentStreak=1;return false;
        }
        if(++opponentStreak<4)return false;
        boolean changed=opponentFace!=0;
        opponentFace=face;opponentStreak=0;
        return changed;
    }
    // Keep the match stock and learned profiles, never carry a previous
    // fighter's gesture, pose, cooldown estimate or damage credit across.
    private void resetFighter(long now){
        dropped();policy.cancel();forecast.reset();lastAir=-5000;risk=0;
        java.util.Arrays.fill(usedAt,-5000);
        lastEnemy=lastSelf=lastPunch=lastStick=stableStick=lastScroll=lastRing=null;
        previousSkills=new Point[0];
        freshDamage=orient=extendedWithoutSelf=downLatched=false;
        lastHp=priorHp=enemyHp=priorTarget=readyFrames=facing=0;
        heading=side>0?-1:1;charges=-1;lastDx=lastDy=0;
        closingSpeed=.60f;
        trailX=-1;dodgeAt=-5000;priorFlash=-1;ranged.reset();rushClock.reset();
        priorEffect=DuelHud.Effect.NONE;effectEnemy=null;
        pressureAt=lastLoss=guardStarted=-5000;chainLiveUntil=0;meterPunch=null;
        counter=chargeAt=chainAt=0;
        counterCast=counterDamageAt=skillDamageAt=-5000;
        attackAt=skillAt=punchAt=enemyAt=hitAt=skillSeen=opener=-5000;
        scrollAt=-30000;
        comboAt=comboLossAt=stickAt=chaseAt=selfAt=moveAt=steeredAt=airCorrectionAt=-5000;
        comboUntil=0;redAt=retreatAt=-5000;sidestepped=false;idleFrames=0;
        state.reset();avoidUntil=enemySubUntil=hurtUntil=escapeUntil=threatUntil=0;
        protectionStep=0;
        enemySubReadyAt=exitPendingUntil=0;
        retrySlot=-1;
        lastSub=-15000;
    }
    private void identifySide(long now,DuelHud hud,int width){
        if(practice)return;
        int n=hud.cues.reserve;
        int vote=n<0||hud.leftCharges<0||hud.rightCharges<0||hud.leftCharges==hud.rightCharges?0:
                n==hud.leftCharges?-1:n==hud.rightCharges?1:0;
        if(vote!=sideVote||now-lastSeen>950)sideStreak=0;
        sideVote=vote;
        // Position is a useful initial guess at spawn. During a crossover
        // compare the four local pips with both meters before correcting it.
        if(vote!=0&&++sideStreak>=(side==0?2:3)&&side!=vote){
            if(side!=0){
                resetFighter(now);
                opponentFace=0;opponentStreak=0;
            }
            side=vote;heading=-side;lastHp=priorHp=enemyHp=priorTarget=0;charges=-1;
        }else if(side==0&&hud.self!=null&&Math.abs(hud.self.x-width*.5f)>width*.105f){
            side=hud.self.x<width*.5f?-1:1;heading=-side;lastHp=0;
        }
    }
    private Command choose(long now,DuelHud hud,int width){
        if(hud==null){
            lastRing=null;
            retrySlot=-1;counterCast=counterDamageAt=skillDamageAt=-5000;
            if(now-lastSeen>450||state.self!=DuelState.Self.AIRBORNE)state.reset();
            else state.clearCast();
            priorEffect=DuelHud.Effect.NONE;effectEnemy=null;
            trailX=-1;redAt=lastLoss=comboLossAt=comboAt=-5000;chainLiveUntil=comboUntil=0;
            overlapAt=-5000;
            stepAt=-5000;sideStreak=0;
            policy.identify(0);opponentStreak=0;
            forecast.reset();risk=0;freshDamage=false;lastScroll=null;
            if(now-chargeAt>METER_WINDOW){charges=-1;meterPunch=null;}
            lastPunch=lastStick=null;priorHp=lastHp=enemyHp=readyFrames=0;counter=0;previousSkills=new Point[0];
            lastSelf=lastEnemy=stableStick=null;hitAt=attackAt=-5000;priorTarget=0;
            policy.cancel();
            return WAIT;
        }
        if(now-lastSeen>3000){
            if(!practice)side=0;
            resetFighter(now);
            opponentFace=0;opponentStreak=0;
        }
        identifySide(now,hud,width);
        if(side!=0){
            // Full-screen practice attacks animate both portraits back into
            // position. A continuing hit sequence must not reset the stick.
            boolean settling=practice&&(hud.combo!=0&&(now<comboUntil||now-comboLossAt<=750)
                    ||state.self==DuelState.Self.AIRBORNE&&now-lastAir<=650);
            boolean changed=policy.identify(settling?0:practice?hud.practiceFace:side<0?hud.leftFace:hud.rightFace);
            boolean other=opponentChanged(settling?0:side<0?hud.rightFace:hud.leftFace);
            if(changed||other)resetFighter(now);
            // Practice portraits flicker during effects. Learning already pauses in begin().
            if(!practice&&policy.changing()){
                waitNote="换人 · 核对角色";
                lastPunch=lastRing=null;
                lastSeen=now;
                return WAIT;
            }
        }
        boolean stable=lastPunch!=null&&lastPunch.distance(hud.punch)<20*hud.scale&&now-lastSeen<1350;
        // The previous red ring may locate a threat for one capture only.
        // Never pass this estimate to an attack or pursuit.
        DuelHud.Effect effect=hud.cues.effect;
        Point source=hud.enemy!=null?hud.enemy:effectEnemy;
        boolean newEffect=stable&&now-lastSeen<=360&&effect!=DuelHud.Effect.NONE&&priorEffect==DuelHud.Effect.NONE;
        priorEffect=effect;effectEnemy=hud.enemy;
        // A released knob can still be displaced in the next screenshot.
        // Do not learn its moving position as the new center of the stick.
        boolean centered=hud.stick!=null&&stableStick!=null&&hud.stick.distance(stableStick)<19*hud.scale;
        boolean stickPair=hud.stick!=null&&lastStick!=null&&hud.stick.distance(lastStick)<19*hud.scale;
        if(origin==null&&stickPair&&(stableStick==null||now-steeredAt>550)){
            stableStick=hud.stick;stickAt=now;
        }else if(centered)stickAt=now;
        boolean joystick=origin!=null||stableStick!=null&&hud.stick!=null&&now-stickAt<1500
                &&hud.stick.distance(stableStick)<72*hud.scale;
        int hp=side<0?hud.leftHp:side>0?hud.rightHp:0;
        int target=side<0?hud.rightHp:side>0?hud.leftHp:0;
        int meter=side<0?hud.rightCharges:hud.leftCharges;
        boolean progress=hud.combo!=0&&Long.bitCount(hud.combo^counter)>=5;
        if(progress)comboAt=now;
        int cap=Math.round(193*hud.scale);
        hp=Math.min(cap,hp);target=Math.min(cap,target);
        risk=(float)forecast.forecast(now,hud,hp);
        int recent=priorHp==0?lastHp:Math.min(lastHp,priorHp+Math.round(hud.scale));
        boolean minorLoss=stable&&hp>0&&recent-hp>=2.5f*hud.scale&&recent-hp<90*hud.scale;
        // Small successive hits can be below the bar threshold per capture.
        if(stable&&hp>0&&lastHp>hp&&priorHp>=lastHp&&priorHp-hp>=2*hud.scale
                &&priorHp-hp<12*hud.scale&&hud.cues.highDigits&&!hud.cues.redFlare&&now-skillAt>650)minorLoss=true;
        boolean spent=side!=0&&meter>=0&&charges==meter+1&&now-chargeAt<=METER_WINDOW;
        boolean live=liveCombo(now,hud,target,progress,!stable||minorLoss||spent||side==0
                ||now<enemySubUntil||now<escapeUntil||now<hurtUntil||hp<=0);
        counter=hud.combo;
        boolean attacking=now-attackAt<1500||live;
        boolean chip=priorTarget>enemyHp&&enemyHp>target&&priorTarget-target>=Math.round(2*hud.scale);
        boolean hit=stable&&attacking&&(progress||enemyHp-target>=2.5f*hud.scale&&enemyHp-target<75*hud.scale||chip);
        priorTarget=stable?enemyHp:0;
        if(hit)hitAt=now;
        boolean confirmed=now-hitAt<policy.grace();
        // Losing one point in the middle of an exchange can
        // signal an enemy substitution even before its marker reappears.
        boolean sameLayout=meterPunch!=null&&meterPunch.distance(hud.punch)<22*hud.scale;
        if(meter>=0&&side!=0){charges=meter;chargeAt=now;meterPunch=hud.punch;}
        // Catch several small hits. Ignore brief jumps above the preceding
        // value when a damage number overlaps the bar.
        // Treat a new red number as early feedback, not every frame of
        // the same floating number. Ignore one-frame readings of a covered bar.
        // Small periodic red numbers can overlap our summon. Preserve a
        // real bar loss or burst as an interrupt, even during a long combo.
        // Repeated burn ticks can show the same small red number once a
        // second while the opponent is off screen. Keep the first warning.
        if(hud.cues.damage&&!freshDamage){
            redTick=now-redAt>=500&&now-redAt<=1450&&Math.abs(redHp-hp)<=2*hud.scale;
            redAt=now;redHp=hp;
        }
        if(minorLoss||hud.cues.burst){redAt=-5000;redTick=false;}
        boolean tick=redTick&&effect==DuelHud.Effect.NONE&&(hud.enemy==null||
                hud.self!=null&&Math.abs(hud.enemy.x-hud.self.x)>355*hud.scale&&hud.cues.trailX<0);
        // During a punch the opponent's red damage text can cover our ring.
        // Do not spend substitution on text alone when our bar is steady.
        boolean outgoingText=hud.self==null&&pressed!=null&&now-punchAt<650
                &&hp>0&&lastHp>0&&hp>=lastHp&&!minorLoss&&!hud.cues.burst;
        boolean ownVisual=state.observeCast(now,hud,!stable||spent||minorLoss||hp<=0||lastHp<=0
                ||hp<lastHp||now<hurtUntil||now<enemySubUntil,
                hitAt>=skillAt&&now-hitAt<=550);
        boolean warningDigits=hud.cues.damage&&!ownVisual&&!outgoingText&&!tick&&(!live||hud.cues.burst||recent-hp>1
                &&(now-comboLossAt>800||now-comboAt>420));
        boolean digits=warningDigits&&!freshDamage&&(!hit||hud.cues.burst);
        freshDamage=hud.cues.damage;
        boolean hurt=stable&&(digits||recent-hp<90*hud.scale&&(recent-hp>=Math.max(4,4*hud.scale)
                ||priorHp-hp>=5*hud.scale&&lastHp>hp));
        boolean repeated=stable&&hp>0&&lastHp>hp&&priorHp>lastHp&&priorHp-hp>=3*hud.scale
                &&priorHp-hp<90*hud.scale;
        hurt|=repeated||minorLoss&&(hud.cues.damage||hud.cues.burst||hud.cues.air>=.35f);
        boolean counterActive=stable&&skillAt==counterCast&&counterCast>lastSub&&now-counterCast<=1550;
        boolean counterDamage=counterActive&&target>0&&counterTarget-target>=3*hud.scale
                &&counterTarget-target<55*hud.scale&&enemyHp-target>=2*hud.scale
                &&!hurt&&!minorLoss&&!hud.cues.damage;
        // A covered bar can jump down by 60+ then recover on the next frame.
        // Require the original health AND damage to the opponent before
        // discarding the spurious loss of control.
        if(counterDamage&&hp>=counterHp-2*hud.scale&&now-counterCast<=1150
                &&(lastHp>0&&hp-lastHp>=45*hud.scale||priorHp>0&&hp-priorHp>=45*hud.scale)){
            state.resetSelf();lastAir=-5000;hurtUntil=threatUntil=0;
            hit=true;hitAt=now;confirmed=true;
        }
        // A one-pixel tick can sustain an established juggle, never start one.
        boolean airTick=stable&&state.self==DuelState.Self.AIRBORNE&&hud.cues.highDigits
                &&hp>0&&lastHp>hp&&lastHp-hp<=2*hud.scale&&hp<=priorHp;
        boolean launched=state.observeSelf(now,hud,hurt,minorLoss||repeated,minorLoss||airTick,hit);
        if(counterDamage&&!launched)counterDamageAt=now;
        if(hurt||minorLoss||launched||hud.down)counterDamageAt=-5000;
        if(launched)lastAir=now;
        if(hit&&!launched)lastAir=-5000;
        priorHp=stable?lastHp:0;
        if(hurt)hurtUntil=now+240;
        if(hurt||minorLoss||now<hurtUntil)waitNote="受击 · 判断反击时机";
        boolean paired=hud.self!=null&&hud.enemy!=null;
        if(paired)sidestepped=false;
        if(!paired)trailX=-1;
        float deltaX=paired?(hud.enemy.x-hud.self.x)/hud.scale:0;
        boolean projectile=paired&&incoming(now,hud,deltaX);
        if(stable&&paired&&now>=stepAt&&now-stepAt<=460&&deltaX*stepHeading>0
                &&hud.pose==DuelPose.State.VISIBLE&&!hurt&&!hit&&!launched&&!hud.cues.burst
                &&Math.abs(hud.enemy.y-hud.self.y)<=42*hud.scale){
            float speed=(stepGap-Math.abs(deltaX))/stepDuration;
            if(speed>=.25f&&speed<=1.05f)closingSpeed+=.25f*(speed-closingSpeed);
        }
        stepAt=-5000;
        boolean substituted=spent&&now>=enemySubUntil&&(now-pressureAt<=PRESSURE_WINDOW||
                now-hitAt<1750||paired&&Math.abs(deltaX)<=330&&target>0&&priorTarget>target);
        // A single drop can be the knockdown hit. Require another hit or
        // a changing combo counter before overriding a prone-pose detection.
        boolean loss=stable&&target>0&&enemyHp>target&&enemyHp-target<55*hud.scale
                &&(now-pressureAt<1700||live);
        if(!stable||substituted||hurt||minorLoss||launched||hud.down||hud.cues.damage&&!ownVisual)
            skillDamageAt=-5000;
        else if(ordinaryPending(now)&&loss&&enemyHp-target>=2.5f*hud.scale)skillDamageAt=now;
        if(substituted||hurt||minorLoss||launched){
            live=false;comboLossAt=-5000;comboUntil=0;
            lastLoss=-5000;
            chainLiveUntil=0;
        }else if(loss){
            boolean continuing=now-lastLoss<=720||progress&&enemyHp-target>=2*hud.scale;
            // A one-pixel oscillation of a covered health bar cannot cancel a retreat.
            if(continuing&&(now>=avoidUntil||progress||enemyHp-target>=2*hud.scale)
                    &&(now>=enemySubUntil||now-guardStarted>=450&&lastLoss>guardStarted)){
                chainLiveUntil=now+420;
                avoidUntil=0;
                threatUntil=0;
                if(now<enemySubUntil)guarded=true;
                hitAt=now;
                confirmed=true;
            }
            lastLoss=now;
        }
        if(live&&now>=avoidUntil){
            confirmed=true;
            if(loss||progress)hitAt=now;
            threatUntil=0;
        }
        boolean chainLive=live||now<chainLiveUntil&&(!hud.down||loss&&enemyHp-target>=3*hud.scale);
        boolean down=hud.down&&!chainLive;
        boolean wasHigh=state.high(now);
        boolean high=state.observeEnemy(now,hud.pose,down,substituted);
        if(!down&&now>=avoidUntil)downLatched=false;
        if(down&&!downLatched||substituted){
            if(now>=avoidUntil||substituted){protectionStep=0;stopGuardMove();}
            avoidUntil=now+RISE_GUARD;opener=-5000;
            if(substituted){
                guardStarted=now;enemySubUntil=avoidUntil;
                enemySubReadyAt=now+15000;exitPendingUntil=0;
                guarded=false;
            }
            downLatched=down;
        }
        // End the escape early only after the key goes dark and both rings return.
        if(practice&&now<escapeUntil&&now-lastSub>=430&&hud.substitute==null
                &&paired&&hud.pose==DuelPose.State.VISIBLE&&!hurt&&!minorLoss&&!launched
                &&!hud.cues.damage&&!hud.cues.burst&&now>=threatUntil&&now>=hurtUntil
                &&Math.abs(deltaX)<=220&&Math.abs(hud.enemy.y-hud.self.y)<=50*hud.scale)
            escapeUntil=now;
        boolean escaping=now<escapeUntil||now<threatUntil;
        boolean ownEffect=ownVisual||chainLive||(attacking&&confirmed||now-skillAt<750||progress)&&!hurt&&!escaping;
        if(!ownEffect&&hud.cues.burst)threatUntil=now+760;
        else if(!ownEffect&&digits)threatUntil=Math.max(threatUntil,now+240);
        if(launched||hurt||now<avoidUntil||now<escapeUntil||now<threatUntil){hitAt=-5000;confirmed=false;}
        if(launched||minorLoss||down||now<hurtUntil||now<avoidUntil||now<enemySubUntil
                ||now<escapeUntil||now<threatUntil||now<walkUntil&&walking!=null&&(!live||timedExit||rising)){
            lastRing=null;
        }else if(hud.enemy!=null){
            lastRing=hud.enemy;ringSeenAt=now;ringUntil=now+RING_MEMORY_MS;reachedRing=false;
        }else if(!stable||now>ringUntil)lastRing=null;
        else if(live&&hud.self!=null&&hud.cues.partialRing!=null&&lastRing!=null&&lastRing==lastEnemy
                &&!reachedRing&&heading>0&&lastDx>0&&now-enemyAt<=RING_MEMORY_MS
                &&hud.cues.partialRing.x-lastRing.x>0&&hud.cues.partialRing.x-lastRing.x<=410*hud.scale
                &&Math.abs(hud.cues.partialRing.y-lastRing.y)<=60*hud.scale
                &&hud.cues.partialRing.x-hud.self.x>165*hud.scale){
            // Slow captures can skip the full red circle as it crosses
            // the buttons. Correct the route once without changing lastEnemy.
            lastRing=hud.cues.partialRing;ringSeenAt=now;ringUntil=now+RING_MEMORY_MS;
        }
        else if(live&&progress&&lastRing!=null&&!reachedRing&&hud.self!=null
                &&(lastRing.x>width*.78f||lastRing.x<width*.22f)){
            // A fresh hit against the wall can push the ring under the keys.
            // Extend pursuit only, never the range used to start a punch.
            ringUntil=Math.max(ringUntil,Math.min(ringSeenAt+2250,now+RING_MEMORY_MS));
        }
        if(!stable||side==0)policy.cancel();
        else {
            if(now<avoidUntil)policy.cancelAttack();
            policy.observe(now,target,hud.scale,hit&&confirmed,hurt,paired&&!high&&!down&&!launched,pressed!=null,
                    Math.abs(deltaX),paired?Math.abs(hud.self.y-hud.enemy.y)/hud.scale:0);
        }
        lastSeen=now;lastHp=hp;enemyHp=target;lastPunch=hud.punch;lastStick=hud.stick;
        boolean litScroll=hud.support(hud.cues.scroll,false);
        boolean scroll=litScroll&&lastScroll!=null&&now-scrollSeenAt<=650
                &&hud.cues.scroll.distance(lastScroll)<=12*hud.scale;
        if(litScroll){lastScroll=hud.cues.scroll;scrollSeenAt=now;}
        else if(!stable)lastScroll=null;
        boolean summon=summonReady(now,hud);
        DuelTactics.Resources resources=resources(now,hud,stable);
        Point[] priorSkills=previousSkills;
        previousSkills=hud.skills;
        // Recovery after a missing HUD can only spend a verified support key.
        // Never authorize a normal attack from an unconfirmed layout.
        if(!stable&&substituted&&sameLayout&&!launched){
            Command defense=protect(now,hud,summon,resources);
            if(defense!=null)return defense;
        }
        if(!stable){
            waitNote="核对战斗按键";
            // The first image cannot authorize a touch, but its paired positions
            // provide the velocity baseline for the first actionable image.
            if(hud.self!=null){lastSelf=hud.self;selfAt=now;}
            if(paired){
                lastEnemy=hud.enemy;enemyAt=now;
                lastDx=(hud.enemy.x-hud.self.x)/hud.scale;
                lastDy=(hud.enemy.y-hud.self.y)/hud.scale;
            }
            return WAIT;
        }
        // Intercept the drop before a queued counter or a continued punch.
        if(!launched&&now<enemySubUntil&&!guarded){
            Command defense=protect(now,hud,summon,resources);
            if(defense!=null)return defense;
        }
        // Completion means the OS accepted the gesture. If the game did
        // not consume it, a still-lit icon and fresh damage permit a retry.
        readyFrames=hud.substitute==null?0:readyFrames+1;
        if((now<hurtUntil||launched&&minorLoss)&&readyFrames>0&&(now-lastSub>=SUB_RETRY||now-lastSub>=900&&readyFrames>=2&&hurt&&minorLoss)&&
                (readyFrames>=2||now-lastSub>=14500)){
            Point counter=readySkill(now,hud,priorSkills,DuelPolicy.UPPER);
            if(counter==null)counter=readySkill(now,hud,priorSkills,DuelPolicy.LOWER);
            if(counter==null)for(Point key:hud.skills){
                if(hud.ordinary(key)&&now-usedAt[skillSlot(key)]>=2800){counter=key;break;}
            }
            return new Command(Action.SUBSTITUTE,hud.substitute,null,72,
                    high||down||now<avoidUntil||counter==null?null:counterSkill(counter));
        }
        // Keep substitution available during hit stun. A single ambiguous
        // pose only suspends movement for this capture.
        if(state.self==DuelState.Self.HIT&&now>=hurtUntil&&now>=avoidUntil){
            waitNote="我方受击 · 等待恢复";
            return WAIT;
        }
        if(state.self==DuelState.Self.UNCERTAIN){
            waitNote="受击 · 确认姿态";
            return WAIT;
        }
        // The opponent may have a substitute again. Check once at the deadline,
        // never on an unrelated opener seconds later. Lifting the punch is the
        // first priority even when we need another frame to recover the stick.
        if(enemySubReadyAt>0&&now>=enemySubReadyAt){
            if(now-enemySubReadyAt<=850&&(pressed!=null&&now-punchAt<=850||now-skillAt<=750
                    ||chainLive&&now-attackAt<=850))exitPendingUntil=now+420;
            enemySubReadyAt=0;
        }
        if(now<exitPendingUntil&&!launched&&now>=hurtUntil&&now>=escapeUntil
                &&now>=avoidUntil&&now>=enemySubUntil){
            retrySlot=-1;
            if(!joystick&&(stableStick==null||hud.stick!=null||now-stickAt>420)){
                waitNote="对手替身计时到 · 停手";
                return WAIT;
            }
            exitPendingUntil=0;
            Point base=origin!=null?origin:stableStick;
            Point me=hud.self!=null?hud.self:now-selfAt<=420?lastSelf:null;
            int away=paired&&Math.abs(deltaX)>25?(deltaX>0?-1:1):-heading;
            if(me==null||inward(me)*away<0)away=0;
            warningSource="subtimer";dodgeAt=now;
            return walk(now,hud,away,me==null||me.y>=base.y?-1:1,false);
        }
        // A completed input is not proof that the game accepted the skill.
        // Protect startup from every punch path, including buffered turns.
        if(retrySlot>=0){
            long age=now-counterCast;
            if(hud.self!=null){lastSelf=hud.self;selfAt=now;}
            if(hud.enemy!=null){lastEnemy=hud.enemy;enemyAt=now;}
            if(paired){
                lastDx=deltaX;lastDy=(hud.enemy.y-hud.self.y)/hud.scale;
            }
            Point lit=null;
            for(Point key:hud.skills)if(hud.ordinary(key)&&skillSlot(key)==retrySlot)lit=key;
            litFrames=lit==null?0:litFrames+1;
            darkFrames=lit!=null?0:darkFrames+1;
            // A consumed counter can connect while its own effects still cover
            // the floor. Stop waiting for the retry timeout on a verified hit.
            if(age>=230&&counterDamageAt>=counterCast
                    ||darkFrames>=2&&age>=280&&hitAt>=counterCast&&confirmed&&!minorLoss){
                retrySlot=-1;
            }else if(!launched&&!down&&now>=hurtUntil){
                if(!repeatedCounter&&litFrames>=2&&age>=450&&age<=1100&&hud.substitute==null&&!high&&now>=avoidUntil)
                    return counterSkill(lit);
                if(age<650||age<1050&&darkFrames<2){
                    waitNote="替身反击 · 等待技能生效";
                    return WAIT;
                }
            }
            if(age>=1050||darkFrames>=2&&age>=650)retrySlot=-1;
        }
        if(counterPending(now)&&hud.substitute==null&&now-lastSub<LANDING_MS-72&&!launched&&now>=hurtUntil){
            waitNote="替身 · 等待落地";
            return WAIT;
        }
        // On the first fresh frame after consumption, counter before retreat or punch.
        if(counterPending(now)&&hud.substitute==null&&!launched&&!down&&!high&&now>=avoidUntil
                &&(!paired||Math.abs(deltaX)<=500&&Math.abs(hud.enemy.y-hud.self.y)<=90*hud.scale)){
            Point skill=readySkill(now,hud,priorSkills,DuelPolicy.UPPER);
            if(skill==null)skill=readySkill(now,hud,priorSkills,DuelPolicy.LOWER);
            if(skill!=null){
                if(paired){
                    lastSelf=hud.self;lastEnemy=hud.enemy;selfAt=enemyAt=now;
                    lastDx=deltaX;
                    lastDy=(hud.enemy.y-hud.self.y)/hud.scale;
                    if(Math.abs(deltaX)>20)heading=deltaX<0?-1:1;
                }
                return counterSkill(skill);
            }
        }
        // Keep the same Android pointer across captures. A real hit, substitution
        // or invalid HUD takes priority over a pending walk.
        if(walking!=null&&origin!=null&&now<walkUntil&&now>=avoidUntil&&!hurt&&!minorLoss&&!launched
                &&(!live||timedExit||rising)
                &&now>=enemySubUntil&&(rising||effectWalk||!paired||projectile||hud.cues.burst
                ||Math.abs(deltaX)<480&&(now-dodgeAt<280||Math.abs(deltaX)>165))){
            // Leave the lane first, then gain distance along it before hitting a wall.
            if(!rising&&!timedExit&&!diagonal&&paired&&now-dodgeAt>=380
                    &&(Math.abs(hud.self.y-dodgeY)>=65*hud.scale||now-dodgeAt>=550)){
                int away=deltaX==0?-heading:deltaX>0?-1:1;
                if(inward(hud)*away>=0){
                    walking=move(Action.RETREAT,hud,away,Math.signum(walking.end.y-origin.y)*.55,CONTINUOUS);
                    diagonal=true;
                }
            }
            return walking;
        }
        boolean landing=now-lastAir<=1000&&hud.self!=null&&hud.cues.air<.32f&&!hurt&&!minorLoss
                &&now>=hurtUntil-170&&now>=escapeUntil&&now>=enemySubUntil&&now-lastSub>1150;
        if(landing&&!launched&&joystick&&now>=avoidUntil){
            lastAir=-5000;state.resetSelf();
            Point base=origin!=null?origin:stableStick;
            double away=inward(hud);
            if(away==0)away=paired?-Math.signum(deltaX):-heading;
            double lane=hud.self.y>=base.y?-1:1;
            lastEnemy=null;enemyAt=-5000;trailX=-1;orient=true;
            return walk(now,hud,away*.95,lane,true);
        }
        if(launched){
            waitNote="我方被击飞 · 等待落地";
            opener=attackAt=-5000;
            lastSelf=lastEnemy=null;
            orient=true;
            policy.cancel();
            return WAIT;
        }
        if(now<avoidUntil)return separate(now,hud,joystick,paired,down);
        if(counterActive&&!paired&&!down&&!minorLoss){
            Command follow=counterLink(now,hud,joystick);
            if(follow!=null)return follow;
        }
        boolean free=!down&&!minorLoss&&!warningDigits&&now>=hurtUntil
                &&now>=escapeUntil&&now>=enemySubUntil;
        if(!live||paired)usedBlueArc=false;
        if(live&&free&&now>=threatUntil&&now-skillAt>=230){
            // Reacquire on the first measured pair after a launch. While
            // tracking a combo do not replace pursuit with an idle sidestep.
            if(paired){
                boolean trackedStick=joystick||hud.stick==null&&stableStick!=null&&now-stickAt<=420;
                Command catchUp=catchCombo(now,hud,trackedStick,deltaX,high,priorSkills,resources);
                if(catchUp!=null)return catchUp;
            }else if(hud.self==null&&pressed==null){
                waitNote="连击中 · 定位落点";
                Point arc=hud.cues.partialRing;
                if(!usedBlueArc&&arc!=null&&hud.enemy!=null&&joystick&&now-comboLossAt<=550){
                    float dx=(hud.enemy.x-arc.x)/hud.scale,dy=(hud.enemy.y-arc.y)/hud.scale;
                    if(Math.abs(dx)<=480&&Math.abs(dy)<=120&&(Math.abs(dx)>165||Math.abs(dy)>54)){
                        usedBlueArc=true;
                        return move(Action.AIR_CHASE,hud,Math.abs(dx)>80?dx:0,Math.abs(dy)>22?dy*1.7:0,110);
                    }
                }
                // Finish a single short step when the moving blue ring
                // disappears. A finite stroke releases the pointer and
                // cannot repeat until another measured pair starts a chase.
                if(hud.enemy!=null&&lastSelf!=null&&origin!=null&&moveAt==airCorrectionAt
                        &&now-selfAt<=390&&now-hitAt<=520){
                    float dx=(hud.enemy.x-lastSelf.x)/hud.scale;
                    float dy=(hud.enemy.y-lastSelf.y)/hud.scale;
                    if(dx*heading>125&&Math.abs(dx)<=590&&Math.abs(dy)<=115
                            &&(Math.abs(dx)>200||Math.abs(dy)>60))
                        return move(Action.AIR_CHASE,hud,dx,Math.abs(dy)>22?dy*1.7:0,110);
                }
            }
        }
        // Intercept a measured rush before the flash/dodge and second-skill
        // branches. At rest keep the scroll until both ordinary keys are out.
        if(!ownVisual&&free&&paired&&scroll&&now-scrollAt>8000&&now-skillAt>750&&!escaping
                &&hud.pose==DuelPose.State.VISIBLE&&!high&&!confirmed&&!chainLive&&!progress
                &&(rushingIntoReach(now,hud,deltaX)||emptySkillFrames>=2
                    &&Math.abs(deltaX)<=165&&Math.abs(hud.enemy.y-hud.self.y)<=60*hud.scale)){
            lastSelf=hud.self;lastEnemy=hud.enemy;selfAt=enemyAt=now;
            lastDx=deltaX;lastDy=(hud.enemy.y-hud.self.y)/hud.scale;
            castReason="guard";
            return tap(Action.SCROLL,hud.cues.scroll);
        }
        if(free&&!paired&&now>=threatUntil){
            if(ordinaryPending(now)&&confirmed&&hitAt>=skillAt&&closeMaskedHit(now,hud)){
                castReason="follow";
                return new Command(Action.PUNCH,hud.punch,null,PRESS_SLICE);
            }
            if(keepClosePress(now,hud))return hold();
        }
        // Smoke can make a grounded caster look airborne on the first frame.
        // A dark mass directly overhead also threatens across different lanes.
        if(newEffect&&hud.self!=null&&!wasHigh&&!down&&!confirmed&&!chainLive
                &&!ownEffect&&!minorLoss&&!hud.cues.damage&&now>=hurtUntil&&now>=escapeUntil
                &&now-dodgeAt>=720&&now-skillAt>900&&now-attackAt>520
                &&(joystick||hud.stick==null&&stableStick!=null&&now-stickAt<=420)){
            boolean local=effect==DuelHud.Effect.OVERHEAD||source==null&&effect==DuelHud.Effect.SMOKE;
            float gap=source==null?0:Math.abs(source.x-hud.self.x)/hud.scale;
            if(local||gap>=155&&gap<=690&&Math.abs(source.y-hud.self.y)<=90*hud.scale){
                Point base=origin!=null?origin:stableStick;
                float lane=(hud.self.y-base.y)/hud.scale;
                double vertical=local?(lane>=0?-1:1):lane>45?-1:lane< -45?1:source.y>=hud.self.y?-1:1;
                warningSource=effect.name().toLowerCase(java.util.Locale.ROOT);
                ranged.seen(now);dodgeAt=now;
                return walk(now,hud,inward(hud)*.55,vertical,false);
            }
        }
        long motionAge=now-enemyAt;
        boolean incomingDash=paired&&lastEnemy!=null&&lastSelf!=null&&motionAge>0&&motionAge<=410
                &&deltaX*lastDx>0&&Math.abs(deltaX)>125&&Math.abs(deltaX)<470
                &&Math.abs(hud.self.y-hud.enemy.y)<52*hud.scale
                &&Math.abs(lastDx)-Math.abs(deltaX)>55
                &&(lastEnemy.x-hud.enemy.x)*Math.signum(deltaX)/hud.scale>Math.max(60,motionAge*.44f);
        boolean warning=paired&&hud.cues.trailX>=0&&hud.cues.burst
                &&Math.abs(hud.self.x-hud.cues.trailX)<235*hud.scale;
        // A knockback can cross our fighter while the blue ring is hidden.
        // Reverse before extending a punch, even if the target is still too high to hit.
        if(joystick&&hud.enemy!=null&&!down&&now>=hurtUntil&&now>=escapeUntil
                &&now>=threatUntil&&!minorLoss&&(high||chainLive||now-hitAt<=650)){
            Point me=paired?hud.self:now-selfAt<=420?lastSelf:null;
            if(me!=null){
                float cross=(hud.enemy.x-me.x)/hud.scale;
                float lane=(hud.enemy.y-me.y)/hud.scale;
                int prior=facing!=0?facing:heading;
                if((high||cross*lastDx<0)&&cross*prior<-(paired?80:150)&&Math.abs(lane)<=100
                        &&(paired||lastEnemy!=null&&(hud.enemy.x-lastEnemy.x)*prior< -120*hud.scale)){
                    heading=cross<0?-1:1;
                    lastDx=cross;lastDy=lane;lastEnemy=hud.enemy;enemyAt=now;
                    if(paired){lastSelf=me;selfAt=now;}
                    return turn(hud,cross,0);
                }
            }
        }
        // Sample the far end of the lane before the trail reaches our fighter.
        boolean due=ranged.near(now)||rushClock.near(now);
        int glow=hud.cues.enemyFlash;
        boolean clear=paired&&!high&&!down&&!confirmed&&!ownEffect&&!chainLive&&!minorLoss
                &&now>=hurtUntil&&now>=escapeUntil&&now-skillAt>750;
        boolean onset=clear&&priorFlash>=0&&now-flashAt<=360&&flashSide*deltaX>0
                &&Math.abs(deltaX)>=175&&Math.abs(deltaX)<=590
                &&Math.abs(hud.self.y-hud.enemy.y)<=65*hud.scale
                &&glow>= (due?4:7)&&glow-priorFlash>=(due?3:5)&&hud.cues.light<.55f;
        priorFlash=paired?glow:-1;flashAt=now;flashSide=deltaX>0?1:-1;
        boolean rushEffect=incomingDash&&(hud.cues.burst||onset||glow>=5);
        if(clear){
            if(rushEffect)rushClock.seen(now);
            else if(projectile||warning||onset&&glow>=7)ranged.seen(now);
        }
        boolean predicted=clear&&due&&incomingDash&&glow>=3;
        boolean danger=onset||rushEffect||predicted;
        // Claim the first close follow-up before the intercept, overlap and
        // second-skill paths. A long chase still needs a new range check.
        boolean afterSkill=free&&!high&&now>=threatUntil&&ordinaryPending(now)&&attackAt>=skillAt;
        boolean landedSkill=afterSkill&&confirmed&&hitAt>=skillAt&&now-hitAt<=850;
        // With two visible markers, contact alone is sufficient after startup.
        // A late health sample should not turn this into a second skill cast.
        boolean contactLink=afterSkill&&now-skillAt>=330&&now-skillAt<=1050
                &&!hud.cues.burst&&Math.abs(deltaX)<=165;
        boolean linkRange=(landedSkill||contactLink)&&paired&&hud.pose==DuelPose.State.VISIBLE
                &&Math.abs(deltaX)<=520&&Math.abs(hud.enemy.y-hud.self.y)<=54*hud.scale;
        if(linkRange&&now-skillAt<230){
            waitNote="近身 · 等待技能起手";
            return WAIT;
        }
        if(linkRange&&Math.abs(deltaX)<=168&&(Math.abs(deltaX)<=32||!orient&&deltaX*facing>=0)){
            lastSelf=hud.self;lastEnemy=hud.enemy;selfAt=enemyAt=now;
            lastDx=deltaX;lastDy=(hud.enemy.y-hud.self.y)/hud.scale;
            castReason=landedSkill?"follow":"contactLink";
            return new Command(Action.PUNCH,hud.punch,null,PRESS_SLICE);
        }
        // Do not let a second ready skill cancel the first few punch frames.
        if(free&&paired&&!high&&now>=threatUntil&&pressed!=null&&chainAt>skillAt
                &&chainAt-skillAt<=1500&&now-chainAt<480&&pressed.distance(hud.punch)<18*hud.scale
                &&Math.abs(deltaX)<=175&&deltaX*facing>=-32
                &&Math.abs(hud.enemy.y-hud.self.y)<=54*hud.scale)
            return hold();
        // Lead only measured enemy motion. Self movement alone cannot trigger a cast.
        if(paired&&!high&&!down&&!minorLoss&&now>=hurtUntil&&now>=escapeUntil
                &&now>=threatUntil&&!projectile&&!warning&&!danger&&hud.pose==DuelPose.State.VISIBLE){
            float distance=Math.abs(deltaX),laneGap=Math.abs(hud.self.y-hud.enemy.y)/hud.scale;
            boolean contact=distance<=185&&laneGap<=55;
            float closing=lastEnemy==null?0:Math.min(Math.abs(lastDx)-distance,
                    (lastEnemy.x-hud.enemy.x)*Math.signum(deltaX)/hud.scale);
            boolean entering=motionAge>=60&&motionAge<=420&&lastDx*deltaX>0
                    &&closing>=35&&closing<=320&&laneGap<=45&&distance<=565
                    &&distance-Math.min(150,closing*210/motionAge)<=420
                    &&!hud.cues.damage&&!hud.cues.burst;
            if(contact&&now-skillAt<330&&(skillAt==usedAt[DuelPolicy.UPPER]||skillAt==usedAt[DuelPolicy.LOWER])){
                waitNote="近身 · 等待技能起手";
                return WAIT;
            }
            if(!linkRange&&(contact||entering)&&now-skillAt>=650&&(distance<=54||!orient&&facing*deltaX>=0)){
                Point key=readySkill(now,hud,priorSkills,DuelPolicy.UPPER);
                if(key==null)key=readySkill(now,hud,priorSkills,DuelPolicy.LOWER);
                // A completed gesture may have been ignored during hit stun.
                if(key==null&&contact)for(Point k:hud.skills){
                    if(!hud.ordinary(k)||now-usedAt[skillSlot(k)]<1250)continue;
                    for(Point old:priorSkills)if(k.distance(old)<=12*hud.scale){key=k;break;}
                    if(key!=null)break;
                }
                if(key!=null&&(entering||pressed!=null||chainLive||now-usedAt[skillSlot(key)]<2800)){
                    lastSelf=hud.self;lastEnemy=hud.enemy;selfAt=enemyAt=now;
                    lastDx=deltaX;lastDy=(hud.enemy.y-hud.self.y)/hud.scale;
                    if(distance>26)heading=deltaX>0?1:-1;
                    castReason=entering?"intercept":"contact";
                    return new Command(Action.SKILL,key,null,110);
                }
            }
        }
        if((projectile||incomingDash&&mayEvade(now)||warning||danger)&&joystick&&!ownEffect&&!high&&!down&&!confirmed&&!chainLive
                &&now-dodgeAt>=720&&now-skillAt>900&&now>=avoidUntil&&now>=hurtUntil){
            float lane=(hud.self.y-(stableStick!=null?stableStick:origin).y)/hud.scale;
            double vertical=lane>45?-1:lane< -45?1:hud.enemy.y>=hud.self.y?-1:1;
            warningSource=predicted?"timed":onset?"onset":projectile?"trail":incomingDash?"dash":"flash";
            dodgeAt=now;
            return walk(now,hud,inward(hud)*.55,vertical,false);
        }
        if(chainLive&&paired&&pressed!=null&&now-punchAt<850&&pressed.distance(hud.punch)<18*hud.scale
                &&Math.abs(deltaX)<=165&&Math.abs(hud.self.y-hud.enemy.y)<=60*hud.scale
                &&now>=hurtUntil&&now>=escapeUntil&&now>=avoidUntil&&!high){
            return hold();
        }
        // Before steering to a remembered ring, keep an in-range punch down.
        if(high&&!down&&!minorLoss&&!hud.cues.damage&&now>=hurtUntil&&now>=escapeUntil
                &&now>=threatUntil&&now>=enemySubUntil){
            Command punch=jugglePunch(now,hud,paired,deltaX);
            if(punch!=null)return punch;
        }
        // A fresh hit against a wall can arrive just as the keys cover
        // the red ring. Require recent paired evidence, a measured blue
        // position and correct facing. A remembered location alone only steers.
        boolean lostRing=hud.enemy==null&&hud.self!=null&&lastRing!=null
                &&!warningDigits&&(ownEffect||effect==DuelHud.Effect.NONE);
        if(lostRing&&live&&free&&loss&&now-comboLossAt<=220&&now-skillAt>=230
                &&lastRing==lastEnemy&&now-enemyAt<=550&&punchAt<enemyAt&&pressed==null
                &&(lastRing.x>width*.78f||lastRing.x<width*.22f)
                &&Math.abs(lastDx)<=360&&Math.abs(lastDy)<=90
                &&Math.abs(lastRing.x-hud.self.x)<=140*hud.scale
                &&Math.abs(lastRing.y-hud.self.y)<=42*hud.scale
                &&(lastRing.x-hud.self.x)*facing>0){
            castReason="combo";
            return new Command(Action.PUNCH,hud.punch,null,PRESS_SLICE);
        }
        if(lostRing&&(Math.abs(lastRing.x-hud.self.x)>165*hud.scale
                ||Math.abs(lastRing.y-hud.self.y)>54*hud.scale||high))
            return approachRing(now,hud,joystick);
        boolean juggleChase=now-hitAt<=1050&&now-attackAt<1800&&!down
                &&!minorLoss&&!hud.cues.damage&&now>=hurtUntil&&now>=escapeUntil&&now>=threatUntil;
        // A short chase can end with blue obscured and red barely moving.
        // Use a single measured correction instead of waiting for a large
        // knockback. Never repeat it without reacquiring blue.
        if(juggleChase&&joystick&&hud.self==null&&hud.enemy!=null&&lastSelf!=null&&lastEnemy!=null
                &&(high||chainLive)&&airCorrectionAt<selfAt&&now-selfAt<=760&&now-enemyAt<=760
                &&now-hitAt<=620&&now-attackAt<=1350&&origin==null
                &&Math.abs(hud.enemy.x-lastEnemy.x)<=62*hud.scale
                &&Math.abs(hud.enemy.y-lastEnemy.y)<=40*hud.scale){
            float gap=(hud.enemy.x-lastSelf.x)/hud.scale,lane=(hud.enemy.y-lastSelf.y)/hud.scale;
            if(gap*heading>=135&&Math.abs(gap)<=390&&Math.abs(lane)<=82)
                return move(Action.AIR_CHASE,hud,gap,Math.abs(lane)>25?lane*1.6:0,Math.abs(gap)>240?155:95);
        }
        if(high){
            waitNote="对手浮空 · 等待落点";
            // Close the horizontal gap when there is no close punch to continue.
            if(juggleChase&&joystick&&hud.self==null){
                Command chase=pursueRed(now,hud,true);
                if(chase!=null)return chase;
            }
            if(hud.enemy!=null){lastEnemy=hud.enemy;enemyAt=now;}
            if(paired){
                lastDx=deltaX;lastDy=(hud.enemy.y-hud.self.y)/hud.scale;
                lastSelf=hud.self;selfAt=now;
                if(!juggleChase&&joystick&&Math.abs(deltaX)>300&&Math.abs(lastDy)<=54
                        &&now>=hurtUntil&&now>=escapeUntil&&now>=threatUntil&&!minorLoss&&!hud.cues.damage
                        &&now-steeredAt>900&&!wasHigh)return turn(hud,deltaX,0);
                if(juggleChase&&joystick&&Math.abs(deltaX)<=640&&Math.abs(lastDy)<=115
                        &&(Math.abs(deltaX)>135||Math.abs(lastDy)>42)){
                    opener=-5000;
                    if(Math.abs(deltaX)>45)heading=deltaX>0?1:-1;
                    return move(Action.AIR_CHASE,hud,Math.abs(deltaX)>105?deltaX:0,
                            Math.abs(lastDy)>24?lastDy*1.8:0,CONTINUOUS);
                }
            }
            opener=-5000;
            return WAIT;
        }
        canSidestep=joystick&&stableStick!=null&&!lostRing&&!live&&now-comboLossAt>750;
        if(down&&now>=avoidUntil){waitNote="已倒地 · 等待起身";return WAIT;}
        // At contact the two ring estimates can swap sides on every capture.
        // Keep facing until the separation is larger than the entry threshold.
        if(paired&&!down&&hud.pose==DuelPose.State.VISIBLE&&now>=avoidUntil
                &&now>=escapeUntil&&now>=hurtUntil&&!minorLoss
                &&Math.abs(deltaX)<=(now-overlapAt<480?76:54)
                &&Math.abs(hud.enemy.y-hud.self.y)<=60*hud.scale){
            overlapAt=now;
            lastSelf=hud.self;lastEnemy=hud.enemy;selfAt=enemyAt=now;
            lastDx=deltaX;lastDy=(hud.enemy.y-hud.self.y)/hud.scale;
            if(now-skillAt>=650){
                Point skill=readySkill(now,hud,priorSkills,DuelPolicy.UPPER);
                if(skill==null)skill=readySkill(now,hud,priorSkills,DuelPolicy.LOWER);
                if(skill!=null)return tap(Action.SKILL,skill);
            }
            if(pressed!=null&&now-punchAt<850&&pressed.distance(hud.punch)<18*hud.scale)return hold();
            return new Command(Action.PUNCH,hud.punch,null,PRESS_SLICE);
        }
        // Do this before continuing any old press, chase or linked gesture.
        if(now<escapeUntil||now<threatUntil&&!resources.enemySub||now<hurtUntil){
            opener=-5000;
            if(hud.self==null)return WAIT;
            if(hud.enemy==null){
                if(!joystick||now>=escapeUntil&&now>=hurtUntil&&now-enemyAt>900)return WAIT;
                Point base=origin!=null?origin:stableStick;
                return move(Action.RETREAT,hud,inward(hud)*.72,hud.self.y>base.y?-1:1,220);
            }
            float dx=(hud.enemy.x-hud.self.x)/hud.scale,dy=(hud.enemy.y-hud.self.y)/hud.scale;
            if(Math.abs(dx)>26)heading=dx>0?1:-1;
            return evade(hud,joystick,dx,dy);
        }
        boolean holding=pressed!=null&&now-punchAt<850&&pressed.distance(hud.punch)<18*hud.scale;
        long elapsed=now-chainAt;
        boolean connecting=confirmed&&hitAt>=chainAt;
        boolean skillLink=skillAt>punchAt&&hitAt>=skillAt&&now-skillAt<1500;
        // A successful scroll can hide the red ring for several captures.
        // The first close-range press may still be linked to that hit.
        if(confirmed&&attacking&&lastEnemy!=null){
            link=DuelLink.predict(paired?Math.abs(deltaX):Math.abs(lastDx),
                    paired?Math.abs(hud.enemy.y-hud.self.y)/hud.scale:Math.abs(lastDy),
                    hud.self!=null,hud.enemy!=null,skillLink,now-hitAt);
        }
        boolean supportLink=scrollAt>punchAt&&hitAt>=scrollAt&&now-scrollAt<1500&&link>=.52;
        boolean extend=holding&&now>=avoidUntil&&(elapsed<1420||connecting);
        // A second observation after a sustained push often arrives 700–900 ms
        // after the launch. Allow a catch only on a newly measured pair.
        boolean catchUp=hud.self!=null&&hud.enemy!=null&&chaseAt>=hitAt&&now-chaseAt<=480
                &&now-hitAt<=1050&&chaseAt>attackAt;
        boolean juggle=(now-hitAt<=650||catchUp)&&now>=hurtUntil&&now>=avoidUntil&&now-attackAt<1500;
        boolean trackedSelf=hud.self!=null&&lastSelf!=null&&now-selfAt<=1100
                &&lastSelf.distance(hud.self)<=290*hud.scale;
        if(hud.self!=null){lastSelf=hud.self;selfAt=now;}
        if(juggle&&hud.self==null){
            Command chase=pursueRed(now,hud,joystick);
            if(chase!=null)return chase;
        }
        // A high flash above the same spot is not evidence that the
        // opponent changed lanes. Never steer up based on that flash.
        if(extend&&hud.enemy!=null&&lastEnemy!=null&&now-enemyAt<850
                &&lastEnemy.y-hud.enemy.y>80*hud.scale&&Math.abs(lastEnemy.x-hud.enemy.x)<125*hud.scale
                &&(connecting||elapsed<520))return hold();
        // Particle effects can obscure BOTH circles during a launch. Bridge
        // only a short opening flash or a series of fresh, confirmed hits.
        if(extend&&practice&&!paired&&lastEnemy!=null&&now-lastSub<2100&&elapsed<1150
                &&now-enemyAt<750&&Math.abs(lastDx)<=150&&Math.abs(lastDy)<=42
                &&hud.self==null&&hud.enemy==null&&!minorLoss&&!hud.cues.damage&&!hud.cues.burst)return hold();
        if(extend&&lastEnemy!=null&&!paired&&
                (hud.enemy==null||lastEnemy.distance(hud.enemy)<165*hud.scale)&&
                (hud.self==null||Math.abs(hud.self.x-lastEnemy.x)<225*hud.scale)&&
                (elapsed<830&&now-enemyAt<800||connecting&&(hit||now-hitAt<510
                        ||now-enemyAt<1150&&link>=.29)))return hold();
        if(hud.self==null)return minorLoss?WAIT:followMaskedCast(now,hud,joystick,landedSkill);
        if(hud.enemy==null){
            // Only bridge a confirmed close-range skill. Never open a fight,
            // steer, or start a second bridge on a remembered position.
            if((skillLink||supportLink)&&link>=.52&&now-enemyAt<700&&now-hitAt<570
                    &&lastEnemy!=null&&facing!=0&&lastDx*facing>=0
                    &&Math.abs(lastDx)<=(supportLink?210:165)
                    &&Math.abs(lastDy)<=54&&steeredAt<=(supportLink?scrollAt:skillAt)){
                float gap=(lastEnemy.x-hud.self.x)*facing/hud.scale;
                float offset=Math.abs(lastEnemy.y-hud.self.y)/hud.scale;
                if(gap>=-18&&gap<=(supportLink?210:165)&&offset<=54){
                    var e=policy.rank(Math.abs(gap),offset,0,risk,true,false,false,0,resources,link);
                    if(e.values[DuelPolicy.PUNCH]>e.values[DuelPolicy.EVADE]){
                        e.allow(DuelPolicy.PUNCH);evaluation=e;
                        return new Command(Action.PUNCH,hud.punch,null,PRESS_SLICE);
                    }
                }
            }
            if(lostRing)return approachRing(now,hud,joystick);
            // Effects, a recent hit, or a remembered airborne ring are not a
            // request to sweep the whole lane. Wait for a real reacquisition.
            if(!joystick||!trackedSelf||now-enemyAt<210||confirmed||now-skillAt<520
                    ||now-scrollAt<800||now-hitAt<600||now-comboAt<420||hud.cues.burst||warningDigits)return WAIT;
            // Search in short passes. Only a measured boundary can turn a
            // blind pass back inside, and only after releasing the stick.
            canSidestep=false;
            long scan=searchStart<0?0:now-searchStart;
            int inside=inward(hud);
            int dir=searchStart<0?(inside!=0?inside:heading):searchHeading;
            // In practice the wall can stop the ring at 30% of screen width.
            // Require a completed push and little progress near the outer third.
            // Latch until release so the running animation cannot undo the turn.
            if(searchStart>=0&&!searchPaused&&scan>=450&&searchOriginX>=0
                    &&(dir<0?hud.self.x:width-hud.self.x)<width*.325f
                    &&Math.abs(hud.self.x-searchOriginX)<=32*hud.scale)
                searchBlocked=true;
            if(searchPaused&&searchStart>=0&&now-pausedAt>=300){
                searchStart=-1;
                if(inside!=0)dir=inside;
                else if(searchBlocked)dir=-dir;
            }else if(scan>=600||inside*dir<0||searchStart>=0&&(searchPaused||searchBlocked)){
                if(!searchPaused)pausedAt=now;
                searchPaused=true;
                waitNote="复核对手位置";
                return WAIT;
            }
            return move(Action.SEARCH,hud,dir,0,CONTINUOUS);
        }
        float dx=deltaX,dy=(hud.enemy.y-hud.self.y)/hud.scale;
        long dt=now-enemyAt;
        if(dt>1800&&now-lastSub>1800&&now-steeredAt>1800&&now-attackAt>1800){
            facing=0;orient=false;opener=-5000;
        }
        boolean separating=dt>0&&dt<1650&&dx*lastDx>0&&Math.abs(dx)-Math.abs(lastDx)>40;
        boolean steady=dt>0&&dt<=620&&lastEnemy!=null&&dx*lastDx>0
                &&Math.abs(dx-lastDx)<54&&Math.abs(dy-lastDy)<30;
        float approach=0;
        if(dt>0&&dt<790&&dx*lastDx>0&&lastEnemy!=null){
            // Separate incoming motion from our own push toward a stationary opponent.
            float incoming=(lastEnemy.x-hud.enemy.x)*Math.signum(dx)/hud.scale;
            float change=Math.min(incoming,Math.abs(lastDx)-Math.abs(dx));
            approach=Math.max(0,Math.min(1,change*400f/(140*Math.max(180,dt))));
        }
        // Limit look-ahead to a fraction of the observed displacement. Only
        // steer with it; range checks always use the latest measured centers.
        float lead=dt>0&&dt<=750?Math.min(.55f,140f/dt):0;
        float x=dx+Math.max(-54,Math.min(54,(dx-lastDx)*lead));
        float y=dy+Math.max(-24,Math.min(24,(dy-lastDy)*lead));
        lastDx=dx;lastDy=dy;lastEnemy=hud.enemy;enemyAt=now;
        if(Math.abs(dx)>26)heading=dx>0?1:-1;
        float gap=Math.abs(dx),offset=Math.abs(dy);
        boolean behind=facing!=0&&facing*dx< -32;
        if(behind&&joystick&&gap<=500&&offset>60&&offset<=125&&hud.pose==DuelPose.State.VISIBLE)
            return turn(hud,dx,dy);
        boolean missed=opener>=0&&now-opener>=1150&&hitAt<opener;
        boolean rangedLink=skillLink&&confirmed&&now-hitAt<policy.grace()&&gap>165;
        boolean launch=(juggle||rangedLink)&&!behind&&offset<=54&&gap>135
                &&(separating||gap>165||now-chaseAt<600);
        float pause=holding?Math.min(1,connecting?Math.max(0,now-hitAt-260)/(float)policy.grace():elapsed/1450f):0;
        DuelPolicy.Evaluation e=policy.rank(gap,offset,approach,risk,confirmed,holding,launch,pause,resources,link);
        // A confirmed ordinary skill takes priority over casting another one.
        // Recheck both rings on arrival after a long push.
        // At the edge of punch range prefer a verified ready skill after escaping.
        boolean punish=practice&&now-lastSub<=1850&&now-skillAt>950&&now-attackAt>=145
                &&gap>105&&gap<=245&&offset<=50&&hud.pose==DuelPose.State.VISIBLE
                &&!holding&&!confirmed&&!behind&&!hud.cues.damage&&!hud.cues.burst
                &&!minorLoss&&now>=threatUntil;
        if(punish){
            Point first=readySkill(now,hud,priorSkills,DuelPolicy.UPPER);
            Point second=readySkill(now,hud,priorSkills,DuelPolicy.LOWER);
            if(first!=null||second!=null){
                if(orient&&joystick)return turn(hud,dx,dy);
                if(!orient){
                    if(first!=null)e.allow(DuelPolicy.UPPER);
                    if(second!=null)e.allow(DuelPolicy.LOWER);
                    evaluation=e;
                    return tap(Action.SKILL,e.best==DuelPolicy.UPPER?first:second);
                }
            }
        }
        boolean closeCounter=practice&&gap<=148&&offset<=42&&hud.pose==DuelPose.State.VISIBLE
                &&now>=threatUntil&&!hud.cues.damage&&!hud.cues.burst&&!minorLoss
                &&(now-lastSub<=1850||policy.changing()||now-skillAt>=420&&now-skillAt<=1050)
                &&!holding&&now-attackAt>=145;
        boolean skillContact=linkRange||closeCounter||skillLink&&(confirmed||catchUp)
                &&(skillAt==usedAt[DuelPolicy.UPPER]||skillAt==usedAt[DuelPolicy.LOWER])
                &&hud.pose==DuelPose.State.VISIBLE&&!hud.cues.damage&&!hud.cues.burst
                &&now>=threatUntil&&offset<=54&&gap<=520;
        boolean skillRange=skillRange(gap,offset);
        // A charging opponent can cross the last 100 units before the next capture.
        // Require measured enemy motion, not just our own forward movement.
        boolean intercept=practice&&approach>=.6f&&gap>165&&gap<=550&&offset<=42
                &&hud.pose==DuelPose.State.VISIBLE&&!hud.cues.damage&&!hud.cues.burst
                &&!confirmed&&!holding&&now>=threatUntil;
        skillRange|=intercept;
        boolean skillWindow=skillRange&&now-skillAt>=650;
        Point upper=skillWindow?readySkill(now,hud,priorSkills,DuelPolicy.UPPER):null;
        Point lower=skillWindow?readySkill(now,hud,priorSkills,DuelPolicy.LOWER):null;

        if(!linkRange&&(upper!=null||lower!=null))skillContact=false;
        if(skillContact){
            if(behind||orient&&gap>26){
                if(!joystick)return WAIT;
                Command face=turn(hud,dx,dy);
                return gap<=150&&offset<=36?face.intoPunch(hud.punch):face;
            }
            if(gap<=165)e.allow(DuelPolicy.PUNCH);
            else if(joystick)e.allow(DuelPolicy.CHASE);
            // The normal dispatch below handles both the dash and its buffered press.
        }
        // Turn first. A learned retreat must not override a confirmed crossover.
        if(!skillContact&&skillRange&&(behind||orient&&gap>26||missed&&gap<=205)){
            if(!joystick)return WAIT;
            Command face=turn(hud,dx,dy);
            return upper==null&&lower==null&&gap<=150&&offset<=48&&!hud.cues.burst&&!hud.cues.damage
                    ?face.intoPunch(hud.punch):face;
        }

        boolean ready=(now-attackAt>=145||confirmed&&hit)&&!behind;
        // After a blind extension, a late reacquisition can already be a
        // protected landing. Recheck the visible pair before firing.
        if(extendedWithoutSelf&&chaseAt>attackAt&&!catchUp&&!juggle){
            extendedWithoutSelf=false;
            return WAIT;
        }
        // Pick the type of action by rule. Scores only break ties between
        // ready ordinary skills or movement options in an unsettled position.
        boolean rush=approach>=.55f&&!confirmed&&gap<=345&&offset<=65;
        boolean counterWindow=ready&&!launch&&!confirmed&&now-skillAt>950;
        boolean cast=ready&&(upper!=null||lower!=null);
        if(!skillContact){
            if(cast){
                if(upper!=null)e.allow(DuelPolicy.UPPER);
                if(lower!=null)e.allow(DuelPolicy.LOWER);
            }else if(extend&&gap<=185&&offset<=54)e.allow(DuelPolicy.HOLD);
            else if(launch&&gap>165&&joystick)e.allow(DuelPolicy.CHASE);
            else if(counterWindow&&rush&&summon&&resources.empty&&now>=enemySubUntil)e.allow(DuelPolicy.SUMMON);
            else if(rush&&gap<=165&&joystick&&!holding&&mayEvade(now))e.allow(DuelPolicy.EVADE);
            else if(ready&&gap<=165&&offset<=54&&!holding)e.allow(DuelPolicy.PUNCH);
            else if(joystick){
                if(gap>115||offset>48)e.allow(DuelPolicy.MOVE);
                if(mayEvade(now)&&gap<=355&&offset<=115&&!confirmed&&(risk>=.4f||approach>.35f||e.best>=0))
                    e.allow(DuelPolicy.EVADE);
            }
        }
        if(e.best<0)return WAIT;
        evaluation=e;
        switch(e.best){
            case DuelPolicy.HOLD: return hold();
            case DuelPolicy.PUNCH: return new Command(Action.PUNCH,hud.punch,null,PRESS_SLICE);
            case DuelPolicy.UPPER: return tap(Action.SKILL,upper);
            case DuelPolicy.LOWER: return tap(Action.SKILL,lower);
            case DuelPolicy.SCROLL: return tap(Action.SCROLL,hud.cues.scroll);
            case DuelPolicy.SUMMON: return tap(Action.SUMMON,hud.cues.summon);
            case DuelPolicy.EVADE: return evade(hud,true,dx,dy);
            case DuelPolicy.CHASE:
                int ms=gap>285?CONTINUOUS:(int)Math.max(100,Math.min(215,(gap-92)*1.2));
                Command dash=move(Action.CHASE,hud,dx,offset>26?dy*1.8:0,ms);
                return gap<=233&&offset<=36&&hud.pose==DuelPose.State.VISIBLE?dash.intoPunch(hud.punch):dash;
            case DuelPolicy.MOVE:
                // Compare pressing on arrival with another move or dodge.
                // Do not let the pre-move score train a punch at the wrong range.
                if(ready&&!holding&&steady&&!separating&&gap>165&&gap<=245&&offset<=32
                        &&risk<.35f&&approach<.3f&&!hud.cues.burst&&!hud.cues.damage
                        &&hud.pose==DuelPose.State.VISIBLE&&now-skillAt>950
                        &&upper==null&&lower==null&&now-attackAt>650){
                    int step=Math.max(95,Math.min(180,Math.round((gap-108)/closingSpeed)));
                    float projected=gap-step*closingSpeed;
                    if(projected<=148){
                        var arrival=policy.rank(projected,offset,approach,risk,false,false,false,0,resources,0);
                        arrival.allow(DuelPolicy.PUNCH);
                        arrival.allow(DuelPolicy.MOVE);
                        if(mayEvade(now))arrival.allow(DuelPolicy.EVADE);
                        if(arrival.best==DuelPolicy.PUNCH){
                            afterStep=arrival;
                            return move(Action.MOVE,hud,dx,0,step).intoPunch(hud.punch);
                        }
                    }
                }
                boolean hasUpper=false,hasLower=false;
                for(Point key:hud.skills)if(hud.ordinary(key)){
                    if(now-usedAt[skillSlot(key)]<2800)continue;
                    if(skillSlot(key)==DuelPolicy.UPPER)hasUpper=true;
                    else hasLower=true;
                }
                e.targetGap=policy.castingGap(hasUpper,hasLower,risk,resources);
                float travel=Math.max(0,gap-e.targetGap);
                boolean align=e.targetGap>0&&gap<=500&&!skillRange;
                x=gap>115&&!align?x:0;y=offset>25?y*2.3f:0;
                int duration=gap>555||e.targetGap==0&&gap>300?CONTINUOUS:
                        (int)Math.max(90,Math.min(e.targetGap==0?255:165,Math.hypot(align?0:travel,y)*.65));
                return move(Action.MOVE,hud,x,y,duration);
            default: return WAIT;
        }
    }
}
