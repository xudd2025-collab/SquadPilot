package cn.local.squadpilot;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.Base64;
import static cn.local.squadpilot.DuelCombat.Action.*;
import cn.local.squadpilot.DuelHud.Point;

/** Synthetic A/B tests. No device, images, network or Android runtime needed. */
public final class CheckDuelAI {
    private static int count;
    private static final long FACE=0x1234567L;
    private static void require(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        count++;
    }
    private static DuelHud frame(int gap,boolean skills,boolean support,boolean damage,boolean burst){
        Point summon=support?new Point(1178,149):null,scroll=support?new Point(1178,249):null;
        return new DuelHud(new Point(1170,497),new Point(183,465),new Point(937,540),
                skills?new Point[]{new Point(1065,420),new Point(1052,540)}:new Point[0],
                new Point(440,450),new Point(440+gap,460),190,190,1,false,2,3,0,1,FACE,FACE,0,
                new DuelHud.Cues(summon,scroll,damage,burst));
    }
    private static DuelCombat.Command pair(DuelCombat ai,DuelHud before,DuelHud now){
        require(ai.decide(1000,before,1320).action==WAIT,"unstable keys");
        return ai.decide(1400,now,1320);
    }
    private static void pressure(){
        for(int gap:new int[]{260,305,320,370,390}){
            var ranged=frame(gap,true,true,false,false);
            for(var before:new DuelHud[]{ranged,frame(gap+140,true,true,false,false)}){
                var skill=pair(new DuelCombat(true),before,ranged);
                require(skill.action==SKILL&&skill.validTarget(ranged),"ordinary skill before closing at "+gap);
            }
        }
        var far=frame(445,false,true,false,false);
        var incoming=frame(305,false,true,false,false);
        var ai=new DuelCombat(true);
        var summon=pair(ai,far,incoming);
        require(summon.action==SUMMON&&summon.at==incoming.cues.summon&&summon.validTarget(incoming),
                "intercept at range "+summon.action);
        require(!summon.validTarget(far),"stale summon center");
        ai.completed(1472,summon);
        require(ai.decide(1700,incoming,1320).action!=SUMMON,"debounce summon");
        require(pair(new DuelCombat(true),incoming,incoming).action==MOVE,"same gap, stationary opponent");
        require(pair(new DuelCombat(true),frame(445,true,true,false,false),incoming).action!=SUMMON,
                "one bad skill reading must not spend summon");
        var near=frame(75,true,true,false,false);
        var coming=frame(235,true,true,false,false);
        ai=new DuelCombat(true);
        var scroll=pair(ai,coming,near);
        require(scroll.action==SCROLL&&scroll.at==near.cues.scroll&&scroll.validTarget(near),"scroll "+scroll.action);
        ai.dropped();
        require(ai.policy.updates()==0,"dropped support must not train");
        require(pair(new DuelCombat(true),frame(235,true,false,false,false),near).action!=SCROLL,"unstable scroll");
        require(pair(new DuelCombat(true),frame(235,false,false,false,false),frame(75,false,false,false,false))
                .action==RETREAT,"sidestep rush with no counter");
        require(pair(new DuelCombat(true),near,near).action==PUNCH,"do not waste scroll on idle target");
        var mid=frame(225,true,false,false,false);
        require(pair(new DuelCombat(true),mid,mid).action==SKILL,"initiate at medium range");
        Point ultimate=new Point(1178,365);
        for(var action:new DuelCombat.Action[]{SKILL,SUMMON,SCROLL,SUBSTITUTE}){
            require(!new DuelCombat.Command(action,ultimate,null,72).validTarget(near),"ultimate excluded "+action);
        }
    }
    private static DuelHud change(DuelHud d,int own,int other,int hp,boolean sub,boolean down,boolean visible){
        return new DuelHud(d.punch,d.stick,sub?d.substitute:null,d.skills,d.self,visible?d.enemy:null,
                190,hp,1,down,own,other,0,1,FACE,FACE,0,d.cues);
    }
    private static void resources(){
        var near=frame(90,true,true,false,false);
        for(var empty:new DuelHud[]{change(near,0,3,190,true,false,true),change(near,1,3,190,false,false,true)})
            require(pair(new DuelCombat(true),empty,empty).action==SKILL,"rebuild missing substitution");
        var sub=change(near,2,2,190,true,false,true);
        for(boolean practice:new boolean[]{false,true}){
            var ai=new DuelCombat(practice);
            for(int round=0;round<4;round++){
                long t=10000+round*6500;
                require(ai.decide(t,near,1320).action==WAIT,"new round");
                var start=ai.decide(t+380,near,1320);
                require(start.action==PUNCH,"open normally with full reserve "+round+" "+start.action);
                ai.completed(t+505,start);
                var guard=ai.decide(t+760,sub,1320);
                if(practice||round<3){
                    require(guard.action==SUMMON&&guard.validTarget(sub),"defend against substitution "+round+" "+guard.action);
                    ai.dropped();
                    require(ai.summonsLeft()==(practice?3:3-round),"dropped gesture keeps stock");
                    guard=ai.decide(t+830,sub,1320);
                    require(guard.action==SUMMON,"retry a discarded decision");
                    ai.completed(t+902,guard);
                    require(ai.summonsLeft()==(practice?3:2-round),"count once");
                    require(ai.decide(t+1230,sub,1320).action==RETREAT,"no second summon under protection");
                    int prior=ai.policy.updates();
                    ai.decide(t+1800,sub,1320);
                    require(ai.policy.updates()==prior+1,"reward avoiding damage during protection");
                }else require(guard.action==RETREAT&&ai.summonsLeft()==0,"fourth match summon forbidden");
                ai.decide(t+2500,null,1320);
            }
        }
        var ai=new DuelCombat(true);
        ai.completed(1525,pair(ai,near,near));
        require(ai.decide(1780,change(near,2,3,181,true,true,true),1320).action==RETREAT,"landing without substitution");
        ai=new DuelCombat(true);
        ai.completed(1525,pair(ai,near,near));
        var hit=ai.decide(1780,change(near,2,3,182,true,false,true),1320);
        require(hit.action==HOLD,"establish combo");
        ai.completed(1905,hit);
        var crossed=ai.decide(2150,change(frame(-90,true,true,false,false),2,3,182,true,false,true),1320);
        require(crossed.action==TURN,"unchanged meter on crossover must not trigger protection or summon");
    }
    private static void continuation(){
        var near=frame(90,true,true,false,false);
        var ai=new DuelCombat(true);
        ai.completed(1525,pair(ai,near,near));
        for(int i=1;i<=26;i++){
            long t=1400+i*375L;
            var h=ai.decide(t,change(near,2,3,190-4*i,true,false,i%5!=0),1320);
            require(h.action==HOLD,"unbroken confirmed string "+i+" "+h.action);
            ai.completed(t+h.duration,h);
        }
        require(ai.decide(11525,null,1320).action==WAIT,"missing HUD stops even a long combo");
        for(int gap:new int[]{90,330}){
            var d=change(frame(gap,true,true,false,false),0,3,190,false,false,true);
            for(boolean dealt:new boolean[]{true,false}){
                ai=new DuelCombat(true);
                var start=pair(ai,d,d);
                require(start.action==SKILL,"skill to rebuild");
                ai.completed(1472,start);
                var masked=change(d,0,3,dealt?178:190,false,false,false);
                var next=ai.decide(1750,masked,1320);
                if(gap>165||!dealt){
                    require(next.action==WAIT,"never start blind after a miss or long cast");
                    continue;
                }
                require(next.action==PUNCH&&next.validTarget(masked),"catch confirmed skill without observing");
                ai.completed(1875,next);
                require(ai.decide(2100,masked,1320).action==HOLD,"short flash");
                require(ai.decide(2990,masked,1320).action!=HOLD,"stop on stale feedback");
            }
        }
        var ranged=frame(335,true,true,false,false);
        var off=new DuelHud(ranged.punch,ranged.stick,ranged.substitute,ranged.skills,ranged.self,
                new Point(775,538),190,190,1,false);
        var align=pair(new DuelCombat(true),off,off);
        require(align.action==MOVE&&align.end.x==align.at.x&&align.end.y>align.at.y,"align before closing");
        ai=new DuelCombat(true);
        ai.completed(1472,pair(ai,ranged,ranged));
        var back=frame(-335,true,true,false,false);
        var turn=ai.decide(1820,back,1320);
        require(turn.action==TURN&&turn.end.x<turn.at.x&&turn.follow==null,"face distant enemy first");
        ai.completed(1940,turn);
        require(ai.decide(2480,back,1320).action==SKILL,"cast after turning");
    }
    private static void safety(){
        var calm=frame(95,true,true,false,false);
        var danger=frame(95,true,true,false,true);
        var damaged=frame(95,true,true,true,false);
        var ai=new DuelCombat(true);
        var punch=pair(ai,calm,calm);
        ai.completed(1525,punch);
        var evade=ai.decide(1750,danger,1320);
        require(evade.action==RETREAT&&evade.follow==null,"unconfirmed punch cannot interrupt a cast");
        var sub=ai.decide(2050,damaged,1320);
        require(sub.action==SUBSTITUTE,"red digits before bar loss");
        ai.completed(2122,sub);
        for(long t:new long[]{2350,2700,3000,3350,3700,4060}){
            var c=ai.decide(t,t>=3000&&t<=3700?danger:calm,1320);
            require(c.action==RETREAT&&c.follow==null,"no premature punch after substitution "+t);
            ai.completed(t+c.duration,c);
        }
        require(ai.decide(4650,calm,1320).action==TURN,"reacquire after cast");
        ai=new DuelCombat(true);
        var current=frame(100,true,true,false,false);
        var first=pair(ai,current,current);
        ai.completed(1525,first);
        var selfFx=new DuelHud(current.punch,current.stick,current.substitute,current.skills,current.self,current.enemy,
                190,180,1,false,2,3,0xff,1,FACE,FACE,0,danger.cues);
        require(ai.decide(1790,selfFx,1320).action==HOLD,"keep a confirmed friendly hit");
        var r=new DuelRisk();
        double low=r.forecast(1000,calm,190);
        r.forecast(1400,damaged,190);
        double high=r.forecast(1800,calm,190);
        require(high>low,"history affects identical current frame");
        r.reset();
        require(r.forecast(1900,calm,190)==low,"reset temporal context");
        System.out.printf(java.util.Locale.ROOT,"Same image, quiet vs recent damage: %.3f -> %.3f%n",low,high);
    }
    private static void feedback(){
        var p=new DuelPolicy();
        p.identify(FACE);p.identify(FACE);
        var a=frame(250,false,false,false,false);
        var b=frame(250,false,false,false,false);
        var before=pair(new DuelCombat(true,p),a,b);
        require(before.action==MOVE,"clean approach");
        for(int i=0;i<12;i++){
            var e=p.rank(250,10,0,.25f,false,false,false,0);
            p.begin(1000,DuelPolicy.MOVE,e,190);
            p.observe(1380,190,1,false,true,true,false,175,10);
            p.begin(2000,DuelPolicy.EVADE,e,190);
            p.observe(2380,190,1,false,false,true,false,310,60);
        }
        var saved=DuelPolicy.load(p.save());
        var after=pair(new DuelCombat(true,saved),a,b);
        require(saved.samples()==24&&after.action==RETREAT,"learned position choice "+after.action);
        System.out.println("Same frames, before vs after movement feedback: "+before.action+" -> "+after.action);
        for(int key:new int[]{DuelPolicy.SCROLL,DuelPolicy.SUMMON}){
            double base=saved.score(key,190,15,false);
            saved.begin(3000,key,190,15,false,190);
            saved.observe(3350,175,1,true,false,true,false);
            double afterHit=saved.score(key,190,15,false);
            require(afterHit>base,"credit support hit "+key);
            saved.begin(4000,key,190,15,false,190);
            saved.observe(5450,190,1,false,false,true,false);
            require(saved.score(key,190,15,false)<afterHit,"penalize missed support "+key);
        }
    }
    private static void spacing(){
        var p=new DuelPolicy();
        p.identify(FACE);p.identify(FACE);
        for(int i=0;i<10;i++){
            for(int slot:new int[]{DuelPolicy.UPPER,DuelPolicy.LOWER}){
                for(int distance:new int[]{240,340}){
                    boolean hit=(slot==DuelPolicy.UPPER)==(distance==340);
                    p.begin(1000,slot,distance,10,false,190);
                    p.observe(2450,hit?175:190,1,hit,false,true,false);
                }
            }
        }
        var restored=DuelPolicy.load(p.save());
        restored.identify(FACE);restored.identify(FACE);
        var r=DuelTactics.Resources.FULL;
        float far=restored.castingGap(true,false,.2f,r),mid=restored.castingGap(false,true,.2f,r);
        System.out.println("Learned ranges from opposite skill feedback: "+far+" / "+mid);
        require(far>290&&mid<=290,"per-slot attack distance");
        var d=frame(335,true,false,false,false);
        require(pair(new DuelCombat(true,restored),d,d).at==d.skills[0],"longer skill at range");
        d=frame(240,true,false,false,false);
        require(pair(new DuelCombat(true,restored),d,d).at==d.skills[1],"more reliable shorter skill");
        var e=p.rank(355,10,0,.2f,false,false,false,0);
        e.targetGap=330;
        p.begin(1000,DuelPolicy.MOVE,e,190);
        p.observe(1500,190,1,false,false,true,false,135,10);
        var after=p.rank(355,10,0,.2f,false,false,false,0);
        require(after.values[DuelPolicy.MOVE]<e.values[DuelPolicy.MOVE],"overshooting loses reward");
    }
    private static void migrate()throws Exception{
        var bytes=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(bytes)){
            out.writeByte(1);out.writeLong(FACE);out.writeInt(42);out.writeFloat(575);
            for(int j=0;j<18;j++)out.writeFloat(j==12?2:0);
        }
        var p=DuelPolicy.load(Base64.getEncoder().encodeToString(bytes.toByteArray()));
        p.identify(FACE);p.identify(FACE);
        require(p.samples()==42&&p.grace()==1006,"restore v1 interval and count");
        require(p.score(2,170,10,false)>p.score(1,170,10,false),"migrate skill head");
        String data=p.save();
        var loaded=DuelPolicy.load(data);
        loaded.identify(FACE);loaded.identify(FACE);
        require(loaded.samples()==42&&loaded.score(2,170,10,false)==p.score(2,170,10,false),"v2 round trip");
        var truncated=DuelPolicy.load(data.substring(0,data.length()-8));
        truncated.identify(FACE);truncated.identify(FACE);
        require(truncated.samples()==0,"partial profile");
        bytes.reset();
        try(var out=new DataOutputStream(bytes)){
            out.writeByte(156);out.writeByte(1);out.writeLong(FACE);out.writeInt(23);out.writeFloat(610);
            for(int j=0;j<70;j++)out.writeFloat(j==60?1.5f:0);
        }
        var prior=DuelPolicy.load(Base64.getEncoder().encodeToString(bytes.toByteArray()));
        prior.identify(FACE);prior.identify(FACE);
        require(prior.samples()==23&&prior.score(DuelPolicy.EVADE,230,12,false)>
                new DuelPolicy().score(DuelPolicy.EVADE,230,12,false),"restore 1.6.0 movement profile");
    }
    public static void main(String[] args)throws Exception{
        pressure();resources();continuation();safety();feedback();spacing();migrate();
        System.out.println(count+" AI checks passed");
    }
}
