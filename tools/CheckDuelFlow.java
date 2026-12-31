package cn.local.squadpilot;

import static cn.local.squadpilot.DuelFlow.Action.*;
import static cn.local.squadpilot.DuelVision.Kind.*;
import cn.local.squadpilot.DuelVision.Kind;
import cn.local.squadpilot.DuelHud.Point;

/** Deterministic decision tests. No screenshots or device required. */
public final class CheckDuelFlow {
    private static int count;
    static void require(boolean ok,String reason){if(!ok)throw new AssertionError(reason);count++;}
    private static DuelFlow.Step step(DuelFlow flow,long now,Kind k){
        var scene=k==LIST?list(0):new DuelVision.Scene(k,213,130,1);
        return flow.next(now,scene,k==Kind.GEAR,null,1320);
    }
    private static DuelVision.Scene list(int index){
        byte[] content=new byte[768];
        for(int i=0;i<content.length;i++)content[i]=(byte)(35*index+i);
        return new DuelVision.Scene(LIST,725,478,1,-1,content);
    }
    private static DuelFlow.Step scan(DuelFlow f,long now,int index){
        require(f.next(now,list(index),false,null,1320).action==WAIT,"moving view");
        return f.next(now+300,list(index),false,null,1320);
    }
    private static void scrolling(){
        for(int depth:new int[]{0,1,6,12,13,21,30}){
            var f=new DuelFlow();
            long t=100;
            for(int i=0;i<depth;i++,t+=2250){
                var move=scan(f,t,i);
                require(move.action==SWIPE&&move.endY<move.y&&move.x==725,"depth "+depth+" row "+i);
            }
            twice(f,t,EMPTY,CLOSE);
            require(!f.seeking(),"await village after scrolling");
        }
        var f=new DuelFlow();
        var normal=scan(f,100,1);
        var retry=scan(f,2400,1);
        require(retry.action==SWIPE&&retry.x!=normal.x,"unchanged view needs a new start point");
        var forward=scan(f,4800,2);
        require(forward.x==normal.x&&forward.endY<forward.y,"progress resets stall");
        scan(f,7100,2);
        var back=scan(f,9400,2);
        require(back.action==SWIPE&&back.endY>back.y,"reverse at bottom");
        twice(f,11900,CHECKED,UNCHECK);
        twice(f,12800,EMPTY,CLOSE);
        f=new DuelFlow();
        for(int i=0;i<4;i++)require(scan(f,100+i*2200,0).action==SWIPE,"no progress recovery");
        require(scan(f,10000,0).action==STOP&&!f.seeking(),"stuck list");
        f=new DuelFlow();
        require(f.next(100,list(1),false,null,1320).action==WAIT,"first list");
        require(f.next(600,list(2),false,null,1320).action==WAIT,"inertia");
        require(f.next(1100,list(2),false,null,1320).action==SWIPE,"settled list");
        require(step(f,83000,LIST).action==STOP,"deadline");
        f=new DuelFlow();
        twice(f,100,Kind.TAB,DuelFlow.Action.TAB);
        twice(f,1300,UNKNOWN_BOX,STOP);
        require(!f.seeking(),"occluded option");
    }
    private static void twice(DuelFlow f,long t,Kind k,DuelFlow.Action a){
        require(step(f,t,k).action==WAIT,"premature "+a);
        require(step(f,t+300,k).action==a,"missing "+a);
    }
    private static DuelFlow scroll(){
        DuelFlow f=new DuelFlow();
        require(!f.seeking()&&f.setup(),"preflight required");
        try{f.entered(10);throw new AssertionError("settings bypass");}catch(IllegalStateException expected){count++;}
        twice(f,100,Kind.START,WAIT);
        twice(f,800,Kind.GEAR,DuelFlow.Action.GEAR);
        twice(f,1800,Kind.TAB,DuelFlow.Action.TAB);
        twice(f,2800,LIST,SWIPE);
        return f;
    }
    static DuelFlow queued(boolean on){
        DuelFlow f=scroll();
        if(on){
            twice(f,3900,CHECKED,UNCHECK);
            twice(f,4500,CHECKED,WAIT);
        }
        twice(f,5400,EMPTY,CLOSE);
        require(!f.seeking(),"missing wait for village");
        require(step(f,6100,NONE).action==WAIT&&!f.seeking(),"unverified map");
        require(step(f,6600,Kind.GEAR).action==WAIT&&f.seeking(),"not ready to find");
        f.entered(7200);
        twice(f,8000,Kind.START,WAIT);
        twice(f,9000,Kind.NINJA,DuelFlow.Action.NINJA);
        twice(f,10500,Kind.START,DuelFlow.Action.START);
        twice(f,12000,Kind.START,WAIT);
        return f;
    }
    private static DuelHud fake(int x,int y,boolean down,int hp,boolean ready){
        return new DuelHud(new Point(1150,495),new Point(175,448),ready?new Point(960,525):null,
                new Point[]{new Point(1040,432)},new Point(440,450),x<0?null:new Point(x,y),hp,190,1,down);
    }
    private static void combat(){
        DuelCombat ai=new DuelCombat();
        var near=fake(598,465,false,190,true);
        var far=fake(953,445,false,190,true);
        var down=fake(550,445,true,190,true);
        var away=fake(-1,0,false,190,true);
        require(ai.decide(10000,far,1320).at==null,"unstable");
        var move=ai.decide(10500,far,1320);
        require(move.action==DuelCombat.Action.MOVE&&move.end.x>move.at.x,"approach");
        var skill=ai.decide(11100,near,1320);
        require(skill.action==DuelCombat.Action.SKILL,"near skill");
        require(ai.decide(11180,near,1320).action==DuelCombat.Action.SKILL,"dropped skill consumed");
        ai.completed(11200,skill);
        require(ai.decide(11400,near,1320).action==DuelCombat.Action.WAIT,"avoid cancelling skill");
        require(ai.decide(11580,near,1320).action==DuelCombat.Action.PUNCH,"near punch");
        var missing=new DuelCombat();
        missing.decide(11000,near,1320);
        var hidden=new DuelHud(down.punch,down.stick,down.substitute,down.skills,null,down.enemy,190,190,1,true);
        require(missing.decide(11300,hidden,1320).action==DuelCombat.Action.RETREAT,"recent self marker");
        require(missing.decide(11700,hidden,1320).action==DuelCombat.Action.WAIT,"expire self marker");
        var retreat=ai.decide(11800,down,1320);
        require(retreat.action==DuelCombat.Action.RETREAT&&retreat.end.x<retreat.at.x,"knockdown");
        require(retreat.keepMoving()&&retreat.duration<=100,"observe distance during retreat");
        ai.completed(11800+retreat.duration,retreat);
        var continued=ai.decide(12300,near,1320);
        require(continued.keepMoving()&&continued.at==retreat.at,"same stick while still close");
        ai.completed(12300+continued.duration,continued);
        require(ai.decide(12420,far,1320).action==DuelCombat.Action.WAIT,"release on separation");
        var correction=ai.decide(12600,down,1320);
        require(correction.action==DuelCombat.Action.RETREAT&&correction.keepMoving(),"close again after release");
        ai.completed(12600+correction.duration,correction);
        require(ai.decide(13100,down,1320).action==DuelCombat.Action.WAIT,"correction time limit");
        require(ai.decide(13200,near,1320).action==DuelCombat.Action.WAIT,"protection ended too early");
        var resume=ai.decide(13500,near,1320);
        require(resume.action==DuelCombat.Action.TURN&&resume.end.x>resume.at.x,"face opponent after retreat");
        ai.completed(13500+resume.duration,resume);
        require(ai.decide(13700,near,1320).action==DuelCombat.Action.SKILL,"retry still lit skill");
        var track=ai.decide(13900,away,1320);
        require(track.action==DuelCombat.Action.APPROACH&&track.end.x>track.at.x&&track.follow==null,
                "follow the last red ring immediately");
        ai.completed(13900+track.duration,track);
        require(ai.decide(14700,away,1320).action==DuelCombat.Action.APPROACH,"keep tracking until arrival or timeout");
        var sub=ai.decide(15000,fake(500,450,false,160,true),1320);
        require(sub.action==DuelCombat.Action.SUBSTITUTE,"substitute");
        require(ai.decide(15200,fake(500,450,false,160,true),1320).action==DuelCombat.Action.SUBSTITUTE,"lost substitute");
        ai.completed(15280,sub);
        require(ai.decide(15450,fake(500,450,false,120,true),1320).action!=DuelCombat.Action.SUBSTITUTE,"sub cooldown");
        require(ai.decide(16000,null,1320).at==null,"lost HUD");
        require(ai.decide(16400,near,1320).at==null,"no recheck");
        require(ai.decide(17000,fake(490,350,false,190,false),1320).end.y<448,"vertical alignment");
        require(ai.decide(17400,fake(490,350,false,180,false),1320).action==DuelCombat.Action.RETREAT,
                "taking damage without substitution preempts alignment");
        ai=new DuelCombat();
        for(int k=0;k<3;k++){
            DuelHud right=new DuelHud(near.punch,near.stick,near.substitute,near.skills,new Point(938,450),
                    new Point(791,420),k==0?190:132,k==2?154:190,1,false);
            require((ai.decide(22000+k*480,right,1320).action==DuelCombat.Action.SUBSTITUTE)==(k==2),"wrong HP side");
        }
    }
    private static DuelHud fighter(int dx,int hp,int enemyHp,int meter,long combo,boolean seen,boolean down){
        return new DuelHud(new Point(1170,495),new Point(183,465),new Point(937,540),
                new Point[]{new Point(1177,365),new Point(1065,420),new Point(1052,540)},
                seen?new Point(440,450):null,seen?new Point(440+dx,460):null,
                hp,enemyHp,1,down,2,meter,combo,1,0x1234567,0x1234567,0x7654321);
    }
    private static DuelHud cooling(DuelHud h){
        return new DuelHud(h.punch,h.stick,h.substitute,new Point[]{h.skills[0]},h.self,h.enemy,
                h.leftHp,h.rightHp,h.scale,h.down,h.leftCharges,h.rightCharges,h.combo,1,0x1234567,0x1234567,0x7654321);
    }
    private static void strings(){
        var ai=new DuelCombat();
        var close=cooling(fighter(92,190,190,3,0,true,false));
        ai.decide(10000,close,1320);
        var punch=ai.decide(10400,close,1320);
        require(punch.action==DuelCombat.Action.PUNCH&&punch.duration<=160,"start continuous press without delaying capture");
        require(ai.decide(10430,close,1320).action==DuelCombat.Action.PUNCH,"no hold before confirmation");
        ai.completed(10740,punch);
        for(int i=1;i<=7;i++){
            long now=10430+i*430;
            var air=fighter(90,190,190-i*4,3,i%2==0?0xff00:0xff,i==1||i>=6,false);
            var hold=ai.decide(now,cooling(air),1320);
            require(hold.action==DuelCombat.Action.HOLD&&hold.at==punch.at,"launch continuation "+i);
            ai.completed(now+hold.duration,hold);
        }
        var fallen=ai.decide(13870,fighter(103,190,160,3,0,true,true),1320);
        require(fallen.action==DuelCombat.Action.RETREAT&&fallen.end.x<fallen.at.x,"release on landing");
        require(ai.decide(14300,close,1320).action==DuelCombat.Action.RETREAT,"recovery");
        ai=new DuelCombat();
        ai.decide(1000,close,1320);
        ai.completed(1710,ai.decide(1400,close,1320));
        var back=fighter(-89,190,180,2,0,true,false);
        var evade=ai.decide(1830,back,1320);
        require(evade.action==DuelCombat.Action.RETREAT&&evade.end.x>evade.at.x,"enemy behind");
        ai=new DuelCombat();
        ai.decide(1000,close,1320);
        ai.completed(1710,ai.decide(1400,close,1320));
        require(ai.decide(1830,fighter(92,190,190,2,0,true,false),1320).action==
                DuelCombat.Action.RETREAT,"enemy spent a point");
        ai=new DuelCombat();
        ai.decide(1000,close,1320);
        ai.completed(1710,ai.decide(1400,close,1320));
        require(ai.decide(1830,fighter(80,174,190,3,0,true,false),1320).action==
                DuelCombat.Action.SUBSTITUTE,"interrupt to substitute");
        ai.completed(1920,ai.decide(1840,fighter(80,172,190,3,0,true,false),1320));
        require(ai.decide(2210,fighter(80,158,190,3,0,true,false),1320).action!=
                DuelCombat.Action.SUBSTITUTE,"debounce substitute");
        ai.decide(2710,fighter(80,158,190,3,0,true,false),1320);
        require(ai.decide(3310,fighter(80,143,190,3,0,true,false),1320).action==
                DuelCombat.Action.SUBSTITUTE,"retry lit key after unconsumed substitute");
        ai=new DuelCombat();
        ai.decide(580,fighter(440,190,190,3,0,true,false),1320);
        ai.decide(1000,fighter(440,190,190,3,0,true,false),1320);
        for(int initial:new int[]{716,526}){
            var rushAI=new DuelCombat(true);
            rushAI.decide(1000,fighter(initial,190,190,3,0,true,false),1320);
            var intercept=rushAI.decide(1378,fighter(526,190,190,3,0,true,false),1320);
            require((intercept.action==DuelCombat.Action.SKILL)==(initial==716),"incoming vs stationary at 526");
        }
        var counterAI=new DuelCombat(true);
        counterAI.decide(1000,fake(530,450,false,190,true),1320);
        var escape=counterAI.decide(1400,fake(530,450,false,172,true),1320);
        require(escape.action==DuelCombat.Action.SUBSTITUTE,"practice escape");
        require(escape.follow!=null&&escape.follow.action==DuelCombat.Action.SKILL
                &&escape.follow.at.x==1040,"buffer counter on substitution");
        counterAI.completed(1490,escape);
        var counterFrame=fake(530,450,false,172,false);
        var response=counterAI.decide(2010,counterFrame,1320);
        require(response.action==DuelCombat.Action.SKILL&&response.validTarget(counterFrame),
                "close counter after consumed substitute: "+response.action);
        var blocked=new DuelCombat(true);
        blocked.decide(1000,fake(530,450,false,190,true),1320);
        var dodge=blocked.decide(1400,fake(530,450,false,172,true),1320);
        blocked.completed(1472,dodge);
        require(dodge.follow.duration==120,"longer skill input");
        blocked.completed(2100,dodge.follow);
        for(int t:new int[]{2220,2379,2450}){
            var lock=blocked.decide(t,counterFrame,1320);
            require(lock.action==DuelCombat.Action.WAIT&&lock.follow==null,"no early linked punch "+t);
        }
        var retry=blocked.decide(2620,counterFrame,1320);
        require(retry.action==DuelCombat.Action.SKILL,"retry lit skill after landing");
        blocked.completed(2740,retry);
        require(blocked.decide(2980,counterFrame,1320).action==DuelCombat.Action.WAIT,"protect retry");
        require(blocked.decide(3250,counterFrame,1320).action==DuelCombat.Action.WAIT,"only one retry");
        require(blocked.decide(3900,counterFrame,1320).action!=DuelCombat.Action.WAIT,"bounded recovery");
        var edgeAI=new DuelCombat(true);
        edgeAI.decide(1000,fake(580,450,false,190,true),1320);
        edgeAI.completed(1490,edgeAI.decide(1400,fake(580,450,false,172,true),1320));
        var edgeFrame=fake(580,450,false,172,false);
        var faceEdge=edgeAI.decide(2010,edgeFrame,1320);
        require(faceEdge.action==DuelCombat.Action.SKILL&&faceEdge.validTarget(edgeFrame),"counter immediately at punch boundary");
        edgeAI.completed(2110,faceEdge);
        require(edgeAI.decide(2390,edgeFrame,1320).action!=DuelCombat.Action.SKILL,"single counter per substitution");
        var retrySub=new DuelCombat();
        retrySub.decide(1000,close,1320);
        var firstSub=retrySub.decide(1400,fighter(80,174,190,3,0,true,false),1320);
        require(firstSub.action==DuelCombat.Action.SUBSTITUTE,"first escape");
        retrySub.completed(1490,firstSub);
        retrySub.decide(1940,fighter(80,174,190,3,0,true,false),1320);
        require(retrySub.decide(2430,fighter(80,160,190,3,0,true,false),1320).action==
                DuelCombat.Action.SUBSTITUTE,"fresh loss with still lit substitute");
        for(int distance:new int[]{115,210,350,0}){
            var test=new DuelCombat();
            var start=fighter(270,190,190,3,0,true,false);
            test.decide(1000,start,1320);
            var cast=test.decide(1420,start,1320);
            require(cast.action==DuelCombat.Action.SKILL,"opening skill");
            test.completed(1510,cast);
            var next=test.decide(2120,fighter(distance==0?270:distance,190,distance==0?190:170,3,0,true,false),1320);
            if(distance==0)require(next.action!=DuelCombat.Action.CHASE,"miss cannot trigger chase");
            if(distance==115)require(next.action==DuelCombat.Action.PUNCH,"punch after close skill");
            if(distance==210)require(next.action==DuelCombat.Action.CHASE&&next.follow!=null,"dash into punch after skill");
            if(distance==350){
                require(next.action==DuelCombat.Action.CHASE&&next.follow==null,"long skill knockback");
                test.completed(2260,next);
                require(test.decide(2600,fighter(120,190,170,3,0,true,false),1320).action==
                        DuelCombat.Action.PUNCH,"resume with a punch when the skill chase reaches contact");
            }
        }
        var threat=fighter(270,190,190,3,0,true,false);
        var counter=ai.decide(1420,threat,1320);
        require(counter.action==DuelCombat.Action.SKILL&&threat.ordinary(counter.at),"intercept");
        ai=new DuelCombat();
        ai.decide(1000,threat,1320);
        require(ai.decide(1420,threat,1320).action==DuelCombat.Action.SKILL,"cast at stationary opponent before closing");
        ai=new DuelCombat();
        ai.decide(1000,close,1320);
        ai.decide(1420,fighter(80,187,190,3,0,true,false),1320);
        require(ai.decide(1840,fighter(80,184,190,3,0,true,false),1320).action==
                DuelCombat.Action.SUBSTITUTE,"small consecutive hits");
        ai=new DuelCombat();
        ai.decide(1000,close,1320);
        ai.completed(1710,ai.decide(1400,close,1320));
        var blind=fighter(0,190,190,3,0,false,false);
        require(ai.decide(2400,blind,1320).action==DuelCombat.Action.WAIT,"lost both markers");
        require(ai.decide(2800,blind,1320).action==DuelCombat.Action.WAIT,"don't press on history");
        ai=new DuelCombat();
        var far=fighter(580,190,190,3,0,true,false);
        ai.decide(1000,far,1320);
        var run=ai.decide(1450,far,1320);
        require(run.keepMoving(),"push stick until in range");
        ai.completed(1760,run);
        var shifted=new DuelHud(far.punch,new Point(245,465),far.substitute,far.skills,far.self,
                new Point(1006,460),190,190,1,false);
        var next=ai.decide(1900,shifted,1320);
        require(next.keepMoving()&&next.at==run.at&&next.end.x==run.end.x,"no joystick drift");
        ai.dropped();
        var ultimateOnly=new DuelHud(close.punch,close.stick,null,new Point[]{close.skills[0]},
                close.self,new Point(595,450),190,190,1,false);
        for(int i=0;i<18;i++){
            long t=3000+420L*i;
            var command=ai.decide(t,ultimateOnly,1320);
            require(command.action!=DuelCombat.Action.SKILL,"never spend reserve");
            if(command.at!=null)ai.completed(t+command.duration,command);
        }
    }
    private static void learning(){
        DuelPolicy p=new DuelPolicy();
        long one=0x1234567L,two=0x777777777777L;
        p.identify(one);p.identify(one);
        double before=p.score(0,115,8,false);
        p.begin(10,0,115,8,false,190);p.cancel();
        p.observe(1250,190,1,false,false,true,false);
        require(p.samples()==0,"cancelled action was learned");
        for(int i=0;i<5;i++){
            p.begin(5000,0,115,8,false,190);
            p.observe(6300,190,1,false,false,true,true);
            p.begin(8000,1,115,8,false,190);
            p.observe(8400,176,1,true,false,true,false);
        }
        require(p.samples()==10&&p.score(0,115,8,false)<before,"miss penalty");
        require(p.score(1,115,8,false)>p.score(0,115,8,false),"prefer effective action");
        DuelPolicy saved=DuelPolicy.load(p.save());
        saved.identify(two);saved.identify(two);
        require(saved.samples()==0&&saved.score(0,115,8,false)==before,"fighter isolation");
        for(int i=0;i<5;i++)saved.identify(one^3);
        require(saved.samples()==10&&saved.score(1,115,8,false)==p.score(1,115,8,false),"restore fighter");
        require(DuelPolicy.load("bad data").samples()==0,"ignore damaged state");
        var ai=new DuelCombat(true,saved);
        var middle=fighter(115,190,190,3,0,true,false);
        ai.decide(1000,middle,1320);
        var c=ai.decide(1400,middle,1320);
        require(c.action==DuelCombat.Action.SKILL,"skill priority even at close range");
        var fresh=new DuelCombat(true);
        fresh.decide(1000,middle,1320);
        require(fresh.decide(1400,middle,1320).action==DuelCombat.Action.SKILL,"untrained skill priority");
    }
    private static void facing(){
        for(int sign:new int[]{1,-1}){
            var ai=new DuelCombat(true);
            var front=cooling(fighter(sign*100,190,190,3,0,true,false));
            var behind=cooling(fighter(-sign*68,190,190,3,0,true,false));
            ai.decide(1000,front,1320);
            ai.completed(1710,ai.decide(1400,front,1320));
            var turn=ai.decide(1830,behind,1320);
            require(turn.action==DuelCombat.Action.TURN&&(turn.end.x-turn.at.x)*sign<0,"turn on crossover");
            require(turn.follow!=null&&turn.follow.at==behind.punch,"buffer punch on a close turn");
            require(ai.decide(1920,behind,1320).action==DuelCombat.Action.TURN,"dropped turn not applied");
            ai.completed(2040,turn);
            var strike=ai.decide(2270,behind,1320);
            require(strike.action==DuelCombat.Action.PUNCH,"resume after facing opponent");
            ai.completed(2270+strike.duration,strike);
            var again=ai.decide(2700,behind,1320);
            require(again.action==DuelCombat.Action.HOLD,"no repeated turns");
            ai.completed(2700+again.duration,again);
            require(ai.decide(3570,behind,1320).action==DuelCombat.Action.TURN,"whiff correction");
            ai.decide(3990,null,1320);
            ai.decide(4410,front,1320);
            require(ai.decide(4830,front,1320).action==DuelCombat.Action.TURN,"turn after occlusion");
        }
    }
    private static DuelHud launch(Point self,Point enemy,int hp,boolean down){
        return new DuelHud(new Point(1272,541),new Point(201,508),new Point(1023,589),
                new Point[]{new Point(1164,460),new Point(1149,589)},self,enemy,208,hp,1.09f,down);
    }
    private static DuelHud launchCooling(DuelHud h){
        return new DuelHud(h.punch,h.stick,h.substitute,new Point[0],h.self,h.enemy,h.leftHp,h.rightHp,h.scale,h.down);
    }
    private static void pursuit(){
        // Measured on the phone. Previously waited for two more captures
        // (863 ms) at 829,546 and reached the target after it landed.
        var start=launch(new Point(470,494),new Point(569,546),164,false);
        var first=launch(null,new Point(593,554),163,false);
        for(int mode=0;mode<=4;mode++){
            var ai=new DuelCombat(true);
            ai.decide(1000,launchCooling(start),1440);
            var punch=ai.decide(1433,start,1440);
            require(punch.action==DuelCombat.Action.PUNCH,"open launch");
            ai.completed(1433+punch.duration,punch);
            var hold=ai.decide(1857,first,1440);
            require(hold.action==DuelCombat.Action.HOLD,"keep early hit");
            ai.completed(1857+hold.duration,hold);
            Point target=switch(mode){
                case 1 -> new Point(287,546);
                case 2 -> new Point(829,352);
                default -> new Point(829,546);
            };
            var chase=ai.decide(2279,launch(null,target,mode==3?163:162,mode==4),1440);
            if(mode!=0){
                require(chase.action!=DuelCombat.Action.CHASE&&chase.follow==null,"reject unconfirmed launch "+mode);
                continue;
            }
            require(chase.action==DuelCombat.Action.CHASE&&chase.end.x>chase.at.x&&chase.follow==null,
                    "chase before blue returns");
            ai.completed(2279+chase.duration,chase);
            var steer=ai.decide(2640,launch(null,new Point(817,554),158,false),1440);
            require(chase.keepMoving()&&steer.action==DuelCombat.Action.CHASE&&steer.at==chase.at
                    &&steer.keepMoving()&&steer.follow==null,"keep the same stick until the next observation");
            ai.completed(2640+steer.duration,steer);
            require(ai.decide(2860,launch(null,new Point(808,554),157,false),1440).at==null,
                    "no repeated push with a lost marker");
            var skill=ai.decide(2980,launch(new Point(550,530),new Point(810,552),158,false),1440);
            require(skill.action==DuelCombat.Action.SKILL&&skill.at.x<1200,"catch with an ordinary skill");
        }
        for(int sign:new int[]{1,-1}){
            var ai=new DuelCombat(true);
            var near=cooling(fighter(100*sign,190,190,3,0,true,false));
            ai.decide(1000,near,1320);
            ai.completed(1475,ai.decide(1350,near,1320));
            var fly=new DuelHud(near.punch,near.stick,null,new Point[]{near.skills[0]},near.self,
                    new Point(440+sign*206,464),190,184,1,false);
            var dash=ai.decide(1700,fly,1320);
            require(dash.action==DuelCombat.Action.CHASE&&dash.follow!=null&&!dash.keepMoving()
                    &&(dash.end.x-dash.at.x)*sign>0,"chase and press both sides");
            require(dash.follow.at==near.punch&&dash.follow.action==DuelCombat.Action.PUNCH,"no ultimate in link");
            ai.completed(1700+dash.duration,dash);
            ai.completed(1700+dash.duration+dash.follow.duration,dash.follow);
            var next=ai.decide(2070,fighter(sign*75,190,179,3,0,true,false),1320);
            require(next.action==DuelCombat.Action.HOLD,"continue after chase");
            ai.completed(2070+next.duration,next);
            require(ai.decide(2420,fighter(sign*84,190,175,3,0,true,true),1320).action==
                    DuelCombat.Action.HOLD,"continue while health is still dropping");
            require(ai.decide(2870,fighter(sign*84,190,175,3,0,true,true),1320).action==
                    DuelCombat.Action.RETREAT,"end chase once damage stops on landing");
        }
        var ai=new DuelCombat(true);
        ai.decide(1000,launchCooling(start),1440);
        ai.completed(1475,ai.decide(1350,start,1440));
        for(int i=1;i<=14;i++){
            long t=1350+350L*i;
            var next=ai.decide(t,launch(null,null,164-4*i,false),1440);
            require(next.action==DuelCombat.Action.HOLD,"keep damaging string beyond four seconds "+i);
            ai.completed(t+next.duration,next);
        }
        require(ai.decide(6600,null,1440).at==null,"release on lost hud");
        ai=new DuelCombat(true);
        ai.decide(1000,launchCooling(start),1440);
        ai.completed(1475,ai.decide(1350,start,1440));
        var flash=ai.decide(1700,launch(null,new Point(590,366),162,false),1440);
        require(flash.action==DuelCombat.Action.HOLD,"do not drop on a vertical flash");
        ai.completed(1700+flash.duration,flash);
        var clear=ai.decide(2050,launch(new Point(475,498),new Point(711,546),158,false),1440);
        require(clear.action==DuelCombat.Action.SKILL,"skill on visible knockback without waiting for closing speed");
        ai=new DuelCombat(true);
        var far=fighter(510,190,190,3,0,true,false);
        ai.decide(1000,far,1320);ai.decide(1350,far,1320);
        var noise=new DuelHud(far.punch,new Point(483,433),null,far.skills,far.self,far.enemy,190,190,1,false);
        require(ai.decide(1700,noise,1320).at==null,"ignore displaced stick");
        require(ai.decide(2050,far,1320).action==DuelCombat.Action.MOVE,"resume as soon as stick returns");
    }
    private static void longLaunch(){
        // 1.5.5 practice log, times relative to 03:24:00. At 6752 the stick
        // detector jumped to a fighter's clothing while the knob was displaced.
        for(int mode=0;mode<6;mode++){
            var ai=new DuelCombat(true);
            var near=launch(new Point(442,522),new Point(453,558),152,false);
            ai.decide(4630,launchCooling(near),1440);
            var punch=ai.decide(4935,launchCooling(near),1440);
            require(punch.action==DuelCombat.Action.PUNCH,"long launch opener");
            ai.completed(5012,punch);
            var initial=ai.decide(5275,launch(new Point(453,516),new Point(449,554),150,false),1440);
            require(initial.action==DuelCombat.Action.HOLD,"hold before knockback");
            ai.completed(5349,initial);
            var obscured=ai.decide(5613,launch(null,null,150,false),1440);
            require(obscured.action==DuelCombat.Action.HOLD,"bridge opening flash");
            ai.completed(5687,obscured);
            var push=ai.decide(5984,launch(null,new Point(789,566),146,false),1440);
            require(push.action==DuelCombat.Action.CHASE&&push.keepMoving()&&push.duration<=160
                    &&push.follow==null&&push.end.x>push.at.x,"start early and don't delay capture");
            ai.completed(5984+push.duration,push);
            var extend=ai.decide(6329,launch(null,new Point(798,554),145,false),1440);
            require(extend.action==DuelCombat.Action.CHASE&&extend.keepMoving()&&extend.at==push.at
                    &&extend.follow==null,"continue until another frame");
            ai.completed(6329+extend.duration,extend);
            Point self=switch(mode){
                case 0 -> new Point(461,526);
                case 2 -> null;
                default -> new Point(574,526);
            };
            var fresh=new DuelHud(near.punch,new Point(483,433),near.substitute,near.skills,self,
                    new Point(814,554),mode==4?185:208,145,1.09f,mode==3);
            var result=ai.decide(mode==5?7130:6752,fresh,1440);
            switch(mode){
                case 0 -> {
                    require(result.action==DuelCombat.Action.SKILL&&fresh.ordinary(result.at),
                            "cast when blue returns in range");
                    ai.completed(6752+result.duration,result);
                    var inReach=ai.decide(6995,launch(new Point(592,526),new Point(818,554),145,false),1440);
                    require(inReach.action!=DuelCombat.Action.SKILL,
                            "avoid duplicate cast");
                }
                case 1 -> require(result.action==DuelCombat.Action.SKILL&&fresh.ordinary(result.at),
                        "catch after two real capture intervals");
                case 2 -> require(result.at==null,"no third blind push");
                case 3 -> require(result.action==DuelCombat.Action.RETREAT,"cancel chase on landing");
                case 4 -> require(result.action==DuelCombat.Action.SUBSTITUTE,"cancel chase when hurt");
                case 5 -> require(result.action!=DuelCombat.Action.SKILL&&result.follow==null,
                        "do not extend an expired catch");
            }
        }
        var ai=new DuelCombat(true);
        var far=fighter(510,190,190,3,0,true,false);
        ai.decide(1000,far,1320);
        var move=ai.decide(1350,far,1320);
        ai.completed(1350+move.duration,move);
        var approach=fighter(255,190,190,3,0,true,false);
        var brake=new DuelHud(far.punch,far.stick,null,new Point[0],far.self,approach.enemy,190,190,1,false);
        var stop=ai.decide(1700,brake,1320);
        require(stop.action==DuelCombat.Action.RETREAT&&stop.keepMoving()&&stop.end.y!=stop.at.y,"redirect forward push into sustained dodge");
        ai.completed(1700+stop.duration,stop);
        var released=new DuelHud(far.punch,new Point(244,465),null,far.skills,far.self,far.enemy,190,190,1,false);
        var resume=ai.decide(2050,released,1320);
        require(resume.action==DuelCombat.Action.MOVE&&!resume.keepMoving()&&resume.at==move.at,
                "short approach from the stable stick center just outside casting range");
    }
    public static void main(String[] args){
        DuelFlow practice=new DuelFlow(true);
        require(practice.practice()&&practice.playing()&&!practice.seeking()&&!practice.setup(),"practice guard");
        for(Kind k:new Kind[]{Kind.GEAR,LIST,Kind.TAB,Kind.NINJA,Kind.START})
            require(step(practice,1200,k).action==WAIT,"practice cannot navigate");
        require(step(practice,5000,Kind.START).action==STOP,"missing practice");
        var respawn=new DuelFlow(true);
        for(int ms=1000;ms<=7000;ms+=500){
            var pause=respawn.next(ms,DuelVision.NONE,false,null,1320,true);
            require(pause.action==WAIT&&pause.command==null,"practice visible during respawn");
        }
        require(respawn.next(10600,DuelVision.NONE,false,null,1320,false).action==STOP,"left practice after respawn");
        practice=new DuelFlow(true);
        var close=fake(541,452,false,190,true);
        require(practice.next(1000,DuelVision.NONE,false,close,1320).action==WAIT,"first sight");
        require(practice.next(1430,DuelVision.NONE,false,close,1320).action==COMBAT,"practice attack");
        for(long t:new long[]{31000L,34000L,600000L,3600000L,86400000L}){
            require(practice.next(t,DuelVision.NONE,false,close,1320).action!=STOP,"unlimited practice");
            require(practice.next(t+420,DuelVision.NONE,false,close,1320).action==COMBAT,"practice still acts");
        }
        require(practice.next(86405000L,DuelVision.NONE,false,null,1320,false).action==STOP,"stop on leaving practice");
        for(boolean on:new boolean[]{false,true}){
            var f=queued(on);
            for(int i=0;i<35;i++)require(step(f,13000+i*400,Kind.START).action==WAIT,"duplicate start");
            require(step(f,99000,NONE).action==STOP&&!f.completed(),"match timeout");
            f=queued(on);
            f.next(14000,DuelVision.NONE,false,fake(840,460,false,190,true),1320);
            require(step(f,17000,NONE).action==WAIT,"round transition");
            twice(f,19000,RESULT,STOP);
            require(f.completed()&&step(f,20100,Kind.START).action==STOP,"terminal settlement");
        }
        DuelFlow f=scroll();
        twice(f,4100,CHECKED,UNCHECK);
        twice(f,5000,UNKNOWN_BOX,WAIT);
        twice(f,6000,CHECKED,WAIT);
        require(step(f,10400,CHECKED).action==STOP&&!f.seeking(),"checkbox didn't change");
        scrolling();
        f=scroll();
        require(step(f,3900,CHECKED).action==WAIT&&step(f,4250,NONE).action==WAIT&&
                step(f,4700,CHECKED).action==WAIT,"nonconsecutive toggle");
        combat();strings();learning();facing();pursuit();longLaunch();
        System.out.println(count+" duel flow and combat checks passed");
    }
}
