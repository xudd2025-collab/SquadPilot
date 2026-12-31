package cn.local.squadpilot;

import cn.local.squadpilot.DuelHud.Point;

/** Openers require both markers. Confirmed hits can bridge short visual gaps. */
final class DuelCombat {
    enum Action { WAIT, SEARCH, MOVE, TURN, CHASE, RETREAT, PUNCH, HOLD, SKILL, SCROLL, SUMMON, SUBSTITUTE }
    static final class Command {
        final Action action;
        final Point at,end;
        final int duration;
        private final boolean continuous;
        final Command follow;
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
    private static final int RISE_GUARD=1650, SUB_RETRY=1350, PRESS_SLICE=125, CONTINUOUS=-1;
    private final boolean practice;
    final DuelPolicy policy;
    private final DuelRisk forecast=new DuelRisk();
    private final DuelLaunch ownLaunch=new DuelLaunch();
    private DuelPolicy.Evaluation evaluation,afterStep;
    private float risk;
    private long scrollAt=-30000,summonAt=-30000,escapeUntil,threatUntil,enemySubUntil;
    private int summonsUsed;
    private boolean summonLatched;
    private Point lastScroll;
    private double link;
    int summonsLeft(){return practice?3:Math.max(0,3-summonsUsed);}
    int skillDistance(){return Math.round(Math.abs(lastDx));}
    String summonNote(){
        return (evaluation!=null&&evaluation.guarding?"替身防守":"技能空档")+" · 通灵"
                +(practice?"":" · 余 "+Math.max(0,summonsLeft()-1));
    }
    private boolean freshDamage;
    String trace(){
        String s="risk="+Math.round(risk*100)+" link="+Math.round(link*100)+" side="+side
                +" stock="+(practice?"practice":Integer.toString(summonsLeft()));
        if(evaluation==null||evaluation.best<0)return s;
        return s+" choice="+evaluation.best+" value="+Math.round(evaluation.values[evaluation.best]*100);
    }
    String retreatNote(long now){
        if(now<escapeUntil)return "替身后 · 拉开距离";
        if(now<avoidUntil)return "对手保护 · 错位避让";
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
    private long lastSeen,enemyAt=-5000,turned,lastSub=-15000,hurtUntil,avoidUntil;
    private long skillAt=-5000,attackAt=-5000,punchAt=-5000,chainAt,hitAt=-5000,chargeAt;
    private long counter,moveAt=-5000,selfAt=-5000,chaseAt=-5000,stickAt=-5000;
    private long steeredAt=-5000;
    private long searchCooldownUntil=-5000,airUntil,comboAt=-5000;
    private long opponentFace,opponentCandidate;
    private int opponentStreak,sideVote,sideStreak;
    private boolean downLatched;
    private String waitNote;
    String waitNote(){return waitNote;}
    private int searchBursts;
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
        origin=sent.keepMoving()?sent.at:null;
        if(origin!=null)moveAt=now;
        switch(sent.action){
            case SKILL -> {attackAt=skillAt=usedAt[skillSlot(sent.at)]=now;}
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
            case CHASE -> {
                extendedWithoutSelf=chaseAt>=selfAt;
                chaseAt=now;
            }
            case SEARCH -> {
                // Searching is a bounded burst. A missing ring during an
                // airborne effect must not turn into an endless sweep.
                // Recheck after a short first step. Pause after every pair.
                searchCooldownUntil=now+(++searchBursts%2==1?390:1100);
            }
            case SUBSTITUTE -> {
                lastSub=now;readyFrames=0;hurtUntil=0;priorHp=0;
                escapeUntil=now+1100;attackAt=enemyAt=-5000;
                policy.cancel();ownLaunch.reset();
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
    private DuelTactics.Resources resources(long now,DuelHud hud){
        int own=side<0?hud.leftCharges:side>0?hud.rightCharges:-1;
        for(Point p:hud.skills)if(hud.ordinary(p)){skillSeen=now;break;}
        // A one-frame occlusion is not evidence that both skills are spent.
        return new DuelTactics.Resources(hud.substitute==null||own==0,now-skillSeen>480,
                now<enemySubUntil,summonsLeft());
    }
    private boolean summonReady(long now,DuelHud hud){
        boolean lit=hud.support(hud.cues.summon,true);
        if(!lit)summonLatched=false;
        // Prefer the actual return of color. Practice can keep the icon lit.
        return lit&&summonsLeft()>0&&now-summonAt>1800&&(!summonLatched||now-summonAt>3800);
    }
    private Command evade(DuelHud hud,boolean joystick,float dx,float dy){
        if(!joystick||Math.abs(dx)>355||Math.abs(dy)>115)return WAIT;
        // Dodge across the lane. At the edge of the floor turn back inwards.
        float lane=(hud.self.y-(stableStick!=null?stableStick:hud.stick).y)/hud.scale;
        double vertical=lane>55?-1:lane< -55?1:dy>0?-1:1;
        return move(Action.RETREAT,hud,-heading,vertical,235);
    }
    private Command turn(DuelHud hud,float dx,float dy){
        // Short deflection to avoid crossing the opponent a second time.
        float horizontal=Math.abs(dx)<20?heading:Math.signum(dx);
        double vertical=Math.abs(dy)>24?Math.copySign(.75,dy):0;
        return move(Action.TURN,hud,horizontal,vertical,Math.abs(dx)<85?85:120);
    }
    // Only extend the same push when the red ring remains far away. Never
    // start another push or attack based on a missing blue ring.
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
        Command result=choose(now,hud,width);
        if(result.action!=Action.HOLD)lift();
        if(result.end==null)origin=null;
        return result;
    }
    void dropped(){lift();origin=null;stepAt=-5000;afterStep=null;}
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
        dropped();policy.cancel();forecast.reset();ownLaunch.reset();risk=0;
        java.util.Arrays.fill(usedAt,-5000);
        lastEnemy=lastSelf=lastPunch=lastStick=stableStick=lastScroll=null;
        previousSkills=new Point[0];
        freshDamage=orient=extendedWithoutSelf=downLatched=false;
        lastHp=priorHp=enemyHp=priorTarget=readyFrames=facing=searchBursts=0;
        heading=side>0?-1:1;charges=-1;lastDx=lastDy=0;
        closingSpeed=.60f;
        turned=now;counter=chargeAt=chainAt=0;
        attackAt=skillAt=punchAt=enemyAt=hitAt=skillSeen=scrollAt=opener=-5000;
        searchCooldownUntil=comboAt=stickAt=chaseAt=selfAt=moveAt=steeredAt=-5000;
        airUntil=avoidUntil=enemySubUntil=hurtUntil=escapeUntil=threatUntil=0;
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
            stepAt=-5000;sideStreak=0;
            policy.identify(0);opponentStreak=0;
            forecast.reset();ownLaunch.reset();risk=0;freshDamage=false;lastScroll=null;charges=-1;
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
            boolean changed=policy.identify(practice?hud.practiceFace:side<0?hud.leftFace:hud.rightFace);
            boolean other=opponentChanged(side<0?hud.rightFace:hud.leftFace);
            if(changed||other)resetFighter(now);
            if(policy.changing()){
                waitNote="换人 · 核对角色";
                lastPunch=null;
                lastSeen=now;
                return WAIT;
            }
        }
        boolean stable=lastPunch!=null&&lastPunch.distance(hud.punch)<20*hud.scale&&now-lastSeen<1350;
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
        boolean attacking=now-attackAt<1500;
        boolean progress=hud.combo!=0&&Long.bitCount(hud.combo^counter)>=5;
        if(progress)comboAt=now;
        counter=hud.combo;
        int cap=Math.round(193*hud.scale);
        hp=Math.min(cap,hp);target=Math.min(cap,target);
        risk=(float)forecast.forecast(now,hud,hp);
        boolean chip=priorTarget>enemyHp&&enemyHp>target&&priorTarget-target>=Math.round(2*hud.scale);
        boolean hit=stable&&attacking&&(progress||enemyHp-target>=2.5f*hud.scale&&enemyHp-target<75*hud.scale||chip);
        priorTarget=stable?enemyHp:0;
        if(hit)hitAt=now;
        boolean confirmed=now-hitAt<policy.grace();
        // Losing one point in the middle of an exchange can
        // signal an enemy substitution even before its marker reappears.
        boolean spent=stable&&side!=0&&meter>=0&&charges==meter+1&&now-chargeAt<950;
        if(meter>=0){charges=meter;chargeAt=now;}
        // Catch several small hits. Ignore brief jumps above the preceding
        // value when a damage number overlaps the bar.
        int recent=priorHp==0?lastHp:Math.min(lastHp,priorHp+Math.round(hud.scale));
        // Treat a new red number as early feedback, not every frame of
        // the same floating number. Ignore one-frame readings of a covered bar.
        boolean digits=hud.cues.damage&&!freshDamage&&(!hit||hud.cues.burst);
        freshDamage=hud.cues.damage;
        boolean hurt=stable&&(digits||recent-hp<90*hud.scale&&(recent-hp>=Math.max(4,4*hud.scale)
                ||priorHp-hp>=5*hud.scale&&lastHp>hp));
        boolean minorLoss=stable&&hp>0&&recent-hp>=2.5f*hud.scale&&recent-hp<90*hud.scale;
        boolean launched=ownLaunch.update(now,hud,hurt,minorLoss,hit);
        priorHp=stable?lastHp:0;
        if(hurt)hurtUntil=now+470;
        boolean paired=hud.self!=null&&hud.enemy!=null;
        float deltaX=paired?(hud.enemy.x-hud.self.x)/hud.scale:0;
        if(stable&&paired&&now>=stepAt&&now-stepAt<=460&&deltaX*stepHeading>0
                &&hud.pose==DuelPose.State.VISIBLE&&!hurt&&!hit&&!launched&&!hud.cues.burst
                &&Math.abs(hud.enemy.y-hud.self.y)<=42*hud.scale){
            float speed=(stepGap-Math.abs(deltaX))/stepDuration;
            if(speed>=.25f&&speed<=1.05f)closingSpeed+=.25f*(speed-closingSpeed);
        }
        stepAt=-5000;
        boolean substituted=attacking&&now-lastSub>1100&&now-enemyAt<1100
                &&spent&&now>=enemySubUntil;
        boolean high=hud.pose==DuelPose.State.HIGH;
        if(high)airUntil=now+900;
        if(hud.pose==DuelPose.State.VISIBLE||hud.down)airUntil=0;
        if(!hud.down&&now>=avoidUntil)downLatched=false;
        if(hud.down&&!downLatched||substituted){
            avoidUntil=now+RISE_GUARD;opener=-5000;
            enemySubUntil=substituted?avoidUntil:0;
            downLatched=hud.down;
        }
        boolean escaping=now<escapeUntil||now<threatUntil;
        boolean ownEffect=(attacking&&confirmed||now-skillAt<750||progress)&&!hurt&&!escaping;
        if(!ownEffect&&(hud.cues.burst||hud.cues.damage&&(escaping||risk>=.42f||hurt)))
            threatUntil=now+760;
        if(launched||hurt||now<avoidUntil||now<escapeUntil||now<threatUntil){hitAt=-5000;confirmed=false;}
        if(!stable||side==0)policy.cancel();
        else {
            if(now<avoidUntil)policy.cancelAttack();
            policy.observe(now,target,hud.scale,hit&&confirmed,hurt,paired&&!high&&!hud.down&&!launched,pressed!=null,
                    Math.abs(deltaX),paired?Math.abs(hud.self.y-hud.enemy.y)/hud.scale:0);
        }
        lastSeen=now;lastHp=hp;enemyHp=target;lastPunch=hud.punch;lastStick=hud.stick;
        if(hud.enemy!=null){
            searchCooldownUntil=-5000;
            searchBursts=0;
        }
        boolean scroll=hud.support(hud.cues.scroll,false)&&lastScroll!=null&&hud.cues.scroll.distance(lastScroll)<=9*hud.scale;
        boolean summon=summonReady(now,hud);
        DuelTactics.Resources resources=resources(now,hud);
        lastScroll=hud.cues.scroll;
        Point[] priorSkills=previousSkills;
        previousSkills=hud.skills;
        if(!stable){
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
        // Completion means the OS accepted the gesture. If the game did
        // not consume it, a still-lit icon and fresh damage permit a retry.
        readyFrames=hud.substitute==null?0:readyFrames+1;
        if((now<hurtUntil||launched&&minorLoss)&&readyFrames>0&&now-lastSub>=SUB_RETRY&&
                (readyFrames>=2||now-lastSub>=14500)){
            return tap(Action.SUBSTITUTE,hud.substitute);
        }
        if(launched){
            waitNote="我方被击飞 · 等待落地";
            opener=attackAt=-5000;
            lastSelf=lastEnemy=null;
            orient=true;
            policy.cancel();
            return WAIT;
        }
        if(high||now<airUntil){
            waitNote="对手浮空 · 等待落点";
            if(hud.enemy!=null){lastEnemy=hud.enemy;enemyAt=now;}
            if(paired){
                lastDx=deltaX;lastDy=(hud.enemy.y-hud.self.y)/hud.scale;
                lastSelf=hud.self;selfAt=now;
            }
            opener=-5000;
            return WAIT;
        }
        if(hud.down&&now>=avoidUntil){waitNote="已倒地 · 等待起身";return WAIT;}
        if(now<avoidUntil)waitNote="等待保护结束";
        // Do this before continuing any old press, chase or linked gesture.
        if(now<escapeUntil||now<threatUntil&&!resources.enemySub||now<hurtUntil){
            opener=-5000;
            if(hud.self==null)return WAIT;
            if(hud.enemy==null){
                if(!joystick||now>=escapeUntil&&now-enemyAt>900)return WAIT;
                return move(Action.RETREAT,hud,0,hud.self.y>stableStick.y?-1:1,205);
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
        if(extend&&lastEnemy!=null&&!paired&&
                (hud.enemy==null||lastEnemy.distance(hud.enemy)<165*hud.scale)&&
                (hud.self==null||Math.abs(hud.self.x-lastEnemy.x)<225*hud.scale)&&
                (elapsed<830&&now-enemyAt<800||connecting&&(hit||now-hitAt<510
                        ||now-enemyAt<1150&&link>=.29)))return hold();
        if(hud.self==null){
            return WAIT;
        }
        if(hud.enemy==null){
            if(now<avoidUntil)return now-enemyAt<850?evade(hud,joystick,lastDx,lastDy):WAIT;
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
            // Effects, a recent hit, or a remembered airborne ring are not a
            // request to sweep the whole lane. Wait for a real reacquisition.
            if(!joystick||!trackedSelf||now-enemyAt<510||confirmed||now-skillAt<1050
                    ||now-scrollAt<2300||now-hitAt<1150||now-comboAt<850||hud.cues.burst||hud.cues.damage)return WAIT;
            if(now<searchCooldownUntil){waitNote="等待对手出现";return WAIT;}
            // Follow a distant opponent towards the edge for one short
            // observation. Do not reverse just because we crossed center.
            if(searchBursts==0&&lastEnemy!=null&&now-enemyAt<=1200
                    &&Math.abs(lastEnemy.x-hud.self.x)>175*hud.scale)
                heading=lastEnemy.x>hud.self.x?1:-1;
            else if(hud.self.x<width*.40f)heading=1;
            else if(hud.self.x>width*.60f)heading=-1;
            else if(searchBursts>0&&searchBursts%2==0&&now-turned>2000){heading=-heading;turned=now;}
            return move(Action.SEARCH,hud,heading,0,205);
        }
        float dx=deltaX,dy=(hud.enemy.y-hud.self.y)/hud.scale;
        long dt=now-enemyAt;
        if(dt>1800&&now-steeredAt>1800&&now-attackAt>1800){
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
        lastDx=dx;lastDy=dy;lastEnemy=hud.enemy;enemyAt=turned=now;
        if(Math.abs(dx)>26)heading=dx>0?1:-1;
        float gap=Math.abs(dx),offset=Math.abs(dy);
        if(now<avoidUntil){
            if(!resources.enemySub||!summon||gap>355||offset>115)return evade(hud,joystick,dx,dy);
            var guard=policy.rank(gap,offset,approach,risk,false,false,false,0,resources,0);
            guard.allow(DuelPolicy.SUMMON);
            guard.allow(DuelPolicy.EVADE);
            if(guard.best==DuelPolicy.SUMMON){
                evaluation=guard;
                return tap(Action.SUMMON,hud.cues.summon);
            }
            if(joystick)evaluation=guard;
            return evade(hud,joystick,dx,dy);
        }
        boolean behind=facing!=0&&facing*dx< -32;
        boolean missed=opener>=0&&now-opener>=1150&&hitAt<opener;
        boolean rangedLink=skillLink&&confirmed&&now-hitAt<policy.grace()&&gap>165;
        boolean launch=(juggle||rangedLink)&&!behind&&offset<=54&&gap>135
                &&(separating||gap>165||now-chaseAt<600);
        float pause=holding?Math.min(1,connecting?Math.max(0,now-hitAt-260)/(float)policy.grace():elapsed/1450f):0;
        DuelPolicy.Evaluation e=policy.rank(gap,offset,approach,risk,confirmed,holding,launch,pause,resources,link);
        boolean skillRange=gap<=245&&offset<=60||gap<=340&&offset<=54||gap<=420&&offset<=40;
        boolean skillWindow=skillRange&&now-skillAt>(launch||confirmed?530:950);
        Point upper=skillWindow?readySkill(now,hud,priorSkills,DuelPolicy.UPPER):null;
        Point lower=skillWindow?readySkill(now,hud,priorSkills,DuelPolicy.LOWER):null;

        // A turn physically precedes a forward attack. Let the model veto the
        // buffered punch if it wants to dodge, use a skill or reposition instead.
        if(skillRange&&(behind||orient&&gap>26||missed&&gap<=205)){
            if(!joystick)return WAIT;
            double bestSkill=Math.max(upper!=null?e.values[DuelPolicy.UPPER]:0,lower!=null?e.values[DuelPolicy.LOWER]:0);
            if(gap<=355&&e.values[DuelPolicy.EVADE]>Math.max(e.values[DuelPolicy.PUNCH],bestSkill)
                    &&(risk>=.4f||approach>.35f||gap<=150))
                return evade(hud,true,dx,dy);
            Command face=turn(hud,dx,dy);
            return gap<=150&&offset<=48&&!hud.cues.burst&&!hud.cues.damage&&e.values[DuelPolicy.PUNCH]>=bestSkill
                    ?face.intoPunch(hud.punch):face;
        }

        // Positive action mask. Rank all eligible inputs together, including
        // locomotion. Nothing in the action space represents the ultimate.
        boolean ready=(now-attackAt>=145||confirmed&&hit)&&!behind;
        // After a blind extension, a late reacquisition can already be a
        // protected landing. Recheck the visible pair before firing.
        if(extendedWithoutSelf&&chaseAt>attackAt&&!catchUp&&!juggle){
            extendedWithoutSelf=false;
            return WAIT;
        }
        if(ready&&upper!=null)e.allow(DuelPolicy.UPPER);
        if(ready&&lower!=null)e.allow(DuelPolicy.LOWER);
        if(ready&&gap<=165&&offset<=54&&!holding)e.allow(DuelPolicy.PUNCH);
        if(extend&&gap<=185&&offset<=54)e.allow(DuelPolicy.HOLD);
        if(ready&&!launch&&!confirmed&&now-skillAt>950){
            if(scroll&&now-scrollAt>8000&&now-summonAt>2000&&gap<=235&&offset<=65)e.allow(DuelPolicy.SCROLL);
            if(summon&&resources.empty&&gap<=345&&offset<=65)e.allow(DuelPolicy.SUMMON);
        }
        if(joystick){
            if(launch&&gap>165)e.allow(DuelPolicy.CHASE);
            if(!launch&&(gap>115||offset>48))e.allow(DuelPolicy.MOVE);
            if(gap<=355&&offset<=115&&!confirmed&&(risk>=.4f||approach>.35f||e.best>=0))
                e.allow(DuelPolicy.EVADE);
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
                        arrival.allow(DuelPolicy.EVADE);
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
                boolean align=e.targetGap>0&&gap<=420&&!skillRange;
                x=gap>115&&!align?x:0;y=offset>25?y*2.3f:0;
                int duration=gap>475||e.targetGap==0&&gap>300?CONTINUOUS:
                        (int)Math.max(90,Math.min(e.targetGap==0?255:165,Math.hypot(align?0:travel,y)*.65));
                return move(Action.MOVE,hud,x,y,duration);
            default: return WAIT;
        }
    }
}
