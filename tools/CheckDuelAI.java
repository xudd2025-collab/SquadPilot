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
    private static DuelHud corner(int sign,int hp,boolean ready){
        int x=sign>0?1025:295;
        return new DuelHud(new Point(1170,497),new Point(183,465),ready?new Point(937,540):null,
                new Point[0],new Point(x,490),new Point(x-sign*85,500),hp,190,1,false);
    }
    private static DuelHud trail(int sign,int distance){
        var d=frame(sign*390,true,false,false,false);
        return new DuelHud(d.punch,d.stick,d.substitute,d.skills,d.self,d.enemy,190,190,1,false,
                2,3,0,1,FACE,FACE,0,new DuelHud.Cues(null,null,false,false,0,0,-1,d.self.x+sign*distance));
    }
    private static void pressure(){
        for(int sign:new int[]{-1,1}){
            var onset=new DuelCombat(true);
            onset.decide(1000,frame(sign*390,true,false,false,false),1320);
            require(onset.decide(1160,trail(sign,295),1320).action==RETREAT,"dodge on first enemy-side flash");
            var rush=new DuelCombat(true);
            rush.decide(1000,frame(sign*410,true,false,false,false),1320);
            var aimed=rush.decide(1200,frame(sign*240,true,false,false,false),1320);
            require(aimed.aimFrom!=null&&(aimed.aimTo.x-aimed.aimFrom.x)*sign>0
                    &&aimed.aimTo.y>aimed.aimFrom.y,"aim toward current enemy");
            require(aimed.action==SKILL,"intercept fast dash");
            var unarmed=new DuelCombat(true);
            unarmed.decide(1000,frame(sign*410,false,false,false,false),1320);
            require(unarmed.decide(1200,frame(sign*240,false,false,false,false),1320).action==RETREAT,"avoid unarmed dash");
            var lead=new DuelCombat(true);
            lead.decide(1000,frame(sign*650,true,false,false,false),1320);
            require(lead.decide(1200,frame(sign*535,true,false,false,false),1320).action==SKILL,"lead closing target");
            var toward=pair(new DuelCombat(true),trail(sign,295),trail(sign,174));
            require(toward.action==RETREAT&&toward.end.y<toward.at.y,"sidestep approaching trail");
            require(pair(new DuelCombat(true),trail(sign,174),trail(sign,295)).action==SKILL,"ignore receding trail");
            require(pair(new DuelCombat(true),trail(sign,174),trail(sign,174)).action==SKILL,"ignore stationary light");
        }
        var overlap=new DuelCombat(true);
        overlap.decide(1000,frame(9,false,false,false,false),1320);
        for(int i=0;i<6;i++){
            var same=frame(i%2==0?-43:64,false,false,false,false);
            var contact=overlap.decide(1300+300*i,same,1320);
            require(contact.action==(i==0?PUNCH:HOLD),"no left/right jitter on contact "+i);
            overlap.completed(1425+300*i,contact);
        }
        var overlapSkill=frame(4,true,false,false,false);
        require(pair(new DuelCombat(true),overlapSkill,overlapSkill).action==SKILL,"overlap uses ready skill");
        var safe=new DuelCombat(true);
        var farDown=change(frame(330,true,false,false,false),2,3,190,false,true,true);
        require(pair(safe,farDown,farDown).keepMoving(),"keep moving at range during protection");
        var idle=new DuelCombat(true);
        var seen=frame(120,false,false,false,false);
        var hidden=new DuelHud(seen.punch,seen.stick,null,seen.skills,null,seen.enemy,190,190,1,false);
        idle.decide(1000,hidden,1320);
        idle.decide(1350,hidden,1320);
        var dodge=idle.decide(1700,hidden,1320);
        require(dodge.action==RETREAT&&dodge.at.x==dodge.end.x,"sidestep on second idle frame with only enemy visible");
        idle.completed(1865,dodge);
        for(int t=2000;t<4500;t+=200)
            require(idle.decide(t,hidden,1320).action==WAIT,"no repeated blind dodge "+t);
        require(idle.decide(4580,seen,1320).action==PUNCH,"strike as soon as blue returns");
        var stuck=new DuelCombat(true);
        int moves=0;
        for(int t=1000;t<42100;t+=350){
            var cmd=stuck.decide(t,hidden,1320);
            if(cmd.action==WAIT)continue;
            require(cmd.action==RETREAT&&cmd.follow==null,"reacquire without attacking");
            stuck.completed(t+cmd.duration,cmd);
            moves++;
        }
        require(moves>=3&&moves<=15,"recover missing blue without constant steering");
        require(stuck.decide(42400,seen,1320).action==PUNCH,"resume after extended loss");
        var dash=new DuelCombat(true);
        dash.decide(1000,frame(440,false,false,false,false),1320);
        var sidestep=dash.decide(1200,frame(255,false,false,false,false),1320);
        require(sidestep.action==RETREAT&&sidestep.keepMoving(),"evade the initial dash");
        dash.completed(1276,sidestep);
        var counter=dash.decide(1540,frame(105,false,false,false,false),1320);
        require(counter.action==PUNCH,"counter once an unarmed dash reaches contact "+counter.action);
        for(int sign:new int[]{-1,1}){
            var escape=pair(new DuelCombat(true),corner(sign,190,false),corner(sign,181,false));
            require(escape.action==RETREAT&&(escape.end.x-escape.at.x)*sign<0&&escape.end.y<escape.at.y,"escape wall");
            var guard=new DuelCombat(true);
            guard.decide(1000,corner(sign,190,true),1320);
            guard.decide(1350,corner(sign,188,true),1320);
            require(guard.decide(1700,corner(sign,186,true),1320).action==SUBSTITUTE,"chip damage escape");
        }
        for(int gap:new int[]{260,305,320,370,390,430,475,500}){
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
        var near=frame(75,false,true,false,false);
        var coming=frame(235,false,true,false,false);
        ai=new DuelCombat(true);
        var scroll=pair(ai,coming,near);
        require(scroll.action==SCROLL&&scroll.at==near.cues.scroll&&scroll.validTarget(near),"scroll "+scroll.action);
        ai.dropped();
        require(ai.policy.updates()==0,"dropped support must not train");
        require(pair(new DuelCombat(true),frame(235,true,false,false,false),near).action!=SCROLL,"unstable scroll");
        require(pair(new DuelCombat(true),frame(235,false,false,false,false),frame(75,false,false,false,false))
                .action==RETREAT,"sidestep rush with no counter");
        for(int gap:new int[]{-160,-25,0,75,165}){
            var contact=frame(gap,false,true,false,false);
            var defense=new DuelCombat(true);
            var protect=pair(defense,contact,contact);
            require(protect.action==SCROLL&&protect.validTarget(contact),"close scroll without a rush "+gap);
            defense.completed(1472,protect);
            require(defense.decide(2600,contact,1320).action!=SCROLL,"debounce lit scroll");
        }
        require(pair(new DuelCombat(true),frame(75,true,true,false,false),near).action!=SCROLL,
                "one occluded skill frame is not a cooldown");
        var outside=frame(180,false,true,false,false);
        require(pair(new DuelCombat(true),outside,outside).action!=SCROLL,"save scroll outside contact");
        var prone=change(near,2,3,190,true,true,true);
        require(pair(new DuelCombat(true),near,prone).action!=SCROLL,"save scroll during knockdown");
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
    private static DuelHud searchingAt(int x){
        var d=frame(65,false,false,false,false);
        return new DuelHud(d.punch,d.stick,null,d.skills,new Point(x,450),null,
                190,190,1,false,2,3,0,1,FACE,FACE,0,d.cues);
    }
    private static DuelHud guardFrame(int x,int y,int ex,int ey,boolean down){
        return new DuelHud(new Point(1131,481),new Point(179,453),null,new Point[0],
                x<0?null:new Point(x,y),ex<0?null:new Point(ex,ey),185,177,.97039473f,down);
    }
    private static void protectionDistance(){
        // Practice trace at 23:08:52.766. The red ring approaches again above
        // our lane. Previously the second push went UP toward the red ring.
        var ai=new DuelCombat(true);
        ai.decide(1000,guardFrame(414,505,701,365,false),1280);
        var down=guardFrame(485,461,649,373,true);
        var start=ai.decide(1328,down,1280);
        require(start.action==RETREAT&&start.keepMoving()&&start.end.x<start.at.x
                &&start.end.y>start.at.y,"back away from the upper lane");
        ai.dropped();
        start=ai.decide(1430,down,1280);
        require(start.keepMoving()&&ai.trace().contains("guardStep=0"),"dropped push costs no retry");
        ai.completed(1506,start);
        require(ai.decide(1700,guardFrame(601,497,906,377,false),1280).keepMoving(),"maintain separation diagonally");
        var closing=ai.decide(2113,guardFrame(705,501,954,389,false),1280);
        require(closing.action==RETREAT&&closing.keepMoving()&&closing.end.x<closing.at.x
                &&closing.end.y>closing.at.y,"react before horizontal gap closes to 176");
        ai.completed(2189,closing);
        var pressed=ai.decide(2296,guardFrame(737,501,913,445,false),1280);
        require(pressed.keepMoving()&&pressed.at==closing.at&&pressed.end.y>pressed.at.y
                &&ai.trace().contains("guardStep=1"),"correction follows relative distance");
        ai.completed(2372,pressed);
        require(ai.decide(2450,guardFrame(669,469,-1,0,false),1280)==pressed,"brief occlusion holds course");
        require(ai.decide(2520,guardFrame(669,469,-1,0,false),1280).keepMoving(),"continue through marker loss");
        require(ai.decide(2800,down,1280).keepMoving(),"keep running until protection ends");

        for(int sign:new int[]{-1,1}){
            var full=new DuelCombat(true);
            full.decide(1000,guardFrame(640,450,640-sign*105,450,false),1280);
            Point base=null;
            for(int elapsed=0;elapsed<1650;elapsed+=100){
                int mx=640+sign*Math.min(255,elapsed);
                int ex=elapsed>=900&&elapsed<1400?-1:640-sign*105;
                var step=full.decide(1300+elapsed,guardFrame(mx,450,ex,450,elapsed==0),1280);
                require(step.action==RETREAT&&step.keepMoving()&&step.follow==null,
                        "continuous guard at "+elapsed);
                if(base==null)base=step.at;
                require(step.at==base,"same joystick origin "+elapsed);
                if(elapsed==700)require(step.end.x==step.at.x,"switch lane after reaching wall");
                full.completed(1300+elapsed+step.duration,step);
            }
            require(full.trace().contains("guardStep=1"),"one uninterrupted protection run");
            // Mirror the right-edge stall from 23:03:04.740.
            var wall=new DuelCombat(true);
            int x=640+sign*277;
            var corner=guardFrame(x,449,x-sign*131,505,true);
            wall.decide(1000,guardFrame(x,449,x-sign*133,497,false),1280);
            var back=wall.decide(1300,corner,1280);
            require(back.keepMoving()&&(back.end.x-back.at.x)*sign>0,"do not assume wall from position");
            wall.completed(1376,back);
            var lane=wall.decide(1610,guardFrame(x,445,x-sign*136,497,false),1280);
            require(lane.keepMoving()&&lane.end.x==lane.at.x&&lane.end.y<lane.at.y,"sidestep after blocked retreat");
            wall.completed(1686,lane);
            var inward=wall.decide(1790,guardFrame(x-sign*16,401,x-sign*104,493,false),1280);
            require(inward.keepMoving()&&inward.at==back.at&&(inward.end.x-inward.at.x)*sign<0
                    &&inward.end.y<inward.at.y,"leave wall after clearing lane");
            wall.completed(1866,inward);
            var cutoff=wall.decide(1880,guardFrame(x-sign*52,401,x-sign*105,443,false),1280);
            require(cutoff.keepMoving()&&cutoff.end.x==cutoff.at.x,"opponent follows into exit lane");
            wall.completed(1956,cutoff);
            var across=wall.decide(1990,guardFrame(x-sign*125,397,x-sign*134,493,false),1280);
            require(across.keepMoving()&&(across.end.x-across.at.x)*sign<0
                    &&wall.trace().contains("guardStep=1"),"stay on course through crossing");
            wall.completed(2066,across);
            require(wall.decide(2160,corner,1280).keepMoving(),"hold past 850 ms");
            require(wall.decide(2330,corner,1280).keepMoving(),"same continuous retreat");
            require(wall.decide(2460,null,1280).action==WAIT,"release on lost HUD");
        }
        var noise=new DuelCombat(true);
        var close=frame(100,false,false,false,false);
        noise.completed(1476,pair(noise,close,close));
        var first=noise.decide(1600,change(close,2,3,182,false,true,true),1320);
        noise.completed(1676,first);
        require(noise.decide(1780,change(close,2,3,181,false,false,true),1320).action==RETREAT,
                "one pixel of health jitter does not cancel protection");

        // 23:19:19.164: move on the first frame after the summon.
        var slow=new DuelCombat(true);
        var initial=frame(100,true,true,false,false);
        slow.completed(1476,pair(slow,initial,initial));
        var hidden=change(initial,2,2,180,true,false,false);
        var summon=slow.decide(1800,hidden,1320);
        require(summon.action==SUMMON,"cover a slow substitution");
        slow.completed(1919,summon);
        var redOnly=new DuelHud(initial.punch,initial.stick,null,initial.skills,null,new Point(621,473),
                190,180,1,false,2,2,0,1,FACE,FACE,0,initial.cues);
        var sidestep=slow.decide(2148,redOnly,1320);
        require(sidestep.action==RETREAT&&sidestep.keepMoving()
                &&sidestep.end.x==sidestep.at.x&&sidestep.end.y<sidestep.at.y,"leave lane without waiting for scroll");
        slow.completed(2448,sidestep);
        require(slow.decide(2513,redOnly,1320).keepMoving(),"no second support");
        require(slow.decide(3209,redOnly,1320).keepMoving(),"stay off lane until protection ends");
    }
    private static void resources(){
        for(boolean gap:new boolean[]{false,true}){
            var guardAI=new DuelCombat(true);
            var initial=frame(100,true,true,false,false);
            var cast=pair(guardAI,initial,initial);
            guardAI.completed(1472,cast);
            if(gap)guardAI.decide(1600,null,1320);
            var hidden=change(initial,2,2,180,true,false,false);
            var guard=guardAI.decide(1810,hidden,1320);
            require(guard.action==SUMMON&&guard.follow==null,"single summon without ring "+gap);
            guardAI.completed(1882,guard);
            var cover=guardAI.decide(2150,hidden,1320);
            require(cover.action==RETREAT,"move immediately after summon");
            guardAI.completed(2450,cover);
            require(guardAI.decide(2530,hidden,1320).keepMoving(),"maintain steering after support");
        }
        var fallback=new DuelCombat(true);
        var noKeys=frame(100,true,false,false,false);
        var one=new DuelCombat(true);
        one.completed(1472,pair(one,noKeys,noKeys));
        var scrollOnly=new DuelHud(noKeys.punch,noKeys.stick,null,noKeys.skills,noKeys.self,noKeys.enemy,
                190,185,1,false,2,2,0,1,FACE,FACE,0,new DuelHud.Cues(null,new Point(1178,249),false,false));
        var scroll=one.decide(1810,scrollOnly,1320);
        require(scroll.action==SCROLL&&scroll.follow==null&&scroll.validTarget(scrollOnly),"scroll if summon unavailable");
        one.completed(1882,scroll);
        var both=change(frame(100,true,true,false,false),2,2,185,true,false,true);
        require(one.decide(2070,both,1320).action==RETREAT,"ignore newly lit summon after scroll");
        fallback.completed(1472,pair(fallback,noKeys,noKeys));
        var lost=change(noKeys,2,2,180,true,false,false);
        var exit=fallback.decide(1810,lost,1320);
        require(exit.action==RETREAT&&exit.at.x==exit.end.x,"missing support and red marker: leave lane");
        fallback.completed(1995,exit);
        require(fallback.decide(2220,lost,1320).keepMoving(),"continue evasive steering");
        var retry=new DuelCombat(true);
        var initial=frame(100,true,true,false,false);
        retry.completed(1472,pair(retry,initial,initial));
        var dropped=change(initial,2,2,180,true,false,true);
        retry.completed(1922,retry.decide(1810,dropped,1320));
        var bright=change(frame(100,true,true,true,false),2,2,180,true,false,true);
        retry.decide(2050,bright,1320);
        var secondGuard=retry.decide(2580,bright,1320);
        require(secondGuard.action!=SUMMON&&secondGuard.action!=SCROLL,"no support retry despite lit icon");
        retry.decide(2850,bright,1320);
        require(retry.decide(3160,bright,1320).action!=SUMMON,"one support per substitution");
        var staleAI=new DuelCombat(true);
        var baseline=frame(100,true,true,false,false);
        staleAI.completed(1472,pair(staleAI,baseline,baseline));
        staleAI.decide(1700,null,1320);
        require(staleAI.decide(3100,change(baseline,2,2,190,true,false,false),1320).action==WAIT,"stale drop ignored");
        var near=frame(90,true,true,false,false);
        for(var empty:new DuelHud[]{change(near,0,3,190,true,false,true),change(near,1,3,190,false,false,true)})
            require(pair(new DuelCombat(true),empty,empty).action==SKILL,"rebuild missing substitution");
        require(pair(new DuelCombat(true),near,near).action==SKILL,"ready skills before punch");
        near=frame(90,false,false,false,false);
        var sub=change(frame(90,false,true,false,false),2,2,190,true,false,true);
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
                    require(guard.follow==null,"one support instead of a chain");
                    ai.dropped();
                    require(ai.summonsLeft()==(practice?3:3-round),"dropped gesture keeps stock");
                    guard=ai.decide(t+830,sub,1320);
                    require(guard.action==SUMMON,"retry a discarded decision");
                    ai.completed(t+902,guard);
                    require(ai.summonsLeft()==(practice?3:2-round),"count once");
                    var cover=ai.decide(t+1230,sub,1320);
                    require(cover.action==RETREAT&&cover.keepMoving(),"protect with movement after summon");
                    ai.completed(t+1302,cover);
                    require(ai.decide(t+1420,sub,1320).action==RETREAT,"no second summon under protection");
                    int prior=ai.policy.updates();
                    ai.decide(t+1800,sub,1320);
                    require(ai.policy.updates()==prior+1,"reward avoiding damage during protection");
                }else require(guard.action==SCROLL&&guard.validTarget(sub)&&ai.summonsLeft()==0,"scroll only when summons spent");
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
        var continuing=new DuelCombat(true);
        continuing.completed(1525,pair(continuing,near,near));
        var second=continuing.decide(1720,change(near,2,3,184,true,false,true),1320);
        continuing.completed(1850,second);
        var low=continuing.decide(1990,change(near,2,3,178,true,true,true),1320);
        require(low.action==HOLD,"keep striking through a spurious down pose");
        continuing.completed(2115,low);
        var escape=continuing.decide(2270,change(sub,2,2,174,true,true,true),1320);
        require(escape.action==SUMMON,"real substitution wins over consecutive damage");
        var resume=new DuelCombat(true);
        resume.completed(1525,pair(resume,near,near));
        var evade=resume.decide(1780,change(near,2,3,181,true,true,true),1320);
        resume.completed(2015,evade);
        var follow=resume.decide(2180,change(near,2,3,175,true,false,true),1320);
        require(follow.action==PUNCH||follow.action==TURN&&follow.follow!=null,"resume before protection timeout");
        ai.completed(1905,hit);
        var crossed=ai.decide(2150,change(frame(-90,true,true,false,false),2,3,182,true,false,true),1320);
        require(crossed.action==TURN,"unchanged meter on crossover must not trigger protection or summon");
    }
    private static DuelHud counterFrame(int hp,int target,Point me,Point enemy,boolean ready){
        var d=frame(110,true,false,false,false);
        return new DuelHud(d.punch,d.stick,ready?d.substitute:null,ready?d.skills:new Point[]{d.skills[1]},
                me,enemy,hp,target,1,false,3,4,0,1,FACE,FACE,0);
    }
    private static DuelCombat batchCounter(){
        var ai=new DuelCombat(true);
        ai.decide(1000,counterFrame(159,185,null,null,true),1320);
        var sub=ai.decide(1320,counterFrame(153,185,new Point(921,513),null,true),1320);
        require(sub.action==SUBSTITUTE&&sub.follow!=null&&sub.follow.action==SKILL,"counter with no red marker");
        ai.completed(1392,sub);
        ai.completed(2020,sub.follow);
        return ai;
    }
    private static void maskedCounter(){
        // Reproduce the 23:41:41.443 substitute -> skill batch. Damage was
        // first visible at +819 ms, both markers were gone for two seconds.
        var ai=batchCounter();
        var me=new Point(766,489);
        require(ai.decide(2100,counterFrame(151,185,me,null,false),1320).action==WAIT,"protect startup");
        require(ai.decide(2470,counterFrame(159,185,null,null,false),1320).action==WAIT,"no hit yet");
        var impact=counterFrame(151,175,null,null,false);
        var punch=ai.decide(2839,impact,1320);
        require(punch.action==PUNCH&&punch.at==impact.punch&&ai.trace().contains("cast=counter"),
                "counter damage starts punch even through double occlusion");
        ai.completed(2915,punch);
        var hold=ai.decide(3195,impact,1320);
        require(hold.action==HOLD&&hold.at==punch.at,"brief continuation during counter effect");
        ai.completed(3271,hold);
        require(ai.decide(3547,impact,1320).action==WAIT,"release on stale damage");

        for(int mode=0;mode<5;mode++){
            var other=batchCounter();
            other.decide(2110,counterFrame(153,185,me,mode==4?new Point(440,477):null,false),1320);
            if(mode==2)other.decide(2410,null,1320);
            var check=other.decide(2570,counterFrame(mode==3?143:153,mode==0?185:mode==1?184:175,null,null,false),1320);
            if(mode==4)require(check.action==CHASE&&check.end.x<check.at.x&&check.follow==null,
                    "far measured target requires a chase, no punch");
            else require(check.action!=PUNCH&&check.action!=HOLD,"miss, jitter, lost HUD or hit stun "+mode);
        }
        var flash=batchCounter();
        flash.decide(2118,counterFrame(153,185,me,null,false),1320);
        flash.decide(2482,counterFrame(85,183,new Point(714,389),new Point(625,393),false),1320);
        var caught=flash.decide(2838,counterFrame(152,167,null,null,false),1320);
        require(caught.action==PUNCH,"counter damage after covered own bar recovers");
    }
    private static void skillFollow(){
        // Practice trace: the counter key darkened, then a visible hit at
        // +510 ms, a displaced red ring and finally two obscured rings.
        var d=frame(160,true,false,false,false);
        var ai=new DuelCombat(true);
        ai.decide(1000,d,1320);
        var hurt=new DuelHud(d.punch,d.stick,d.substitute,d.skills,d.self,d.enemy,171,190,1,false);
        var escape=ai.decide(1200,hurt,1320);
        require(escape.action==SUBSTITUTE,"counter setup");
        ai.completed(1272,escape);
        var standing=new DuelHud(d.punch,d.stick,null,d.skills,d.self,d.enemy,171,190,1,false);
        var cast=ai.decide(1800,standing,1320);
        require(cast.action==SKILL,"counter cast");
        ai.completed(1920,cast);
        var remaining=new Point[]{d.skills[1]};
        var fx=new DuelHud.Cues(null,null,false,true);
        for(int dt:new int[]{94,187,269,343,510,607,708,810,886}){
            Point me=dt<600?d.self:null;
            Point foe=dt<510?new Point(668,425):dt==510?new Point(606,503):dt==607?new Point(810,400):null;
            int hp=dt<510?190:185-(dt-510)/85;
            var f=new DuelHud(d.punch,d.stick,null,remaining,me,foe,171,hp,1,false,
                    2,3,0,1,0,0,0,dt<700?fx:DuelHud.Cues.NONE);
            var c=ai.decide(1920+dt,f,1320);
            require(c.action==(dt<510?WAIT:dt==510?PUNCH:HOLD),"counter link at "+dt+": "+c.action);
            if(dt==510)require(c.at==f.punch&&ai.trace().contains("cast=follow"),"measured punch on hit");
            if(c.at!=null)ai.completed(1920+dt+c.duration,c);
        }
        require(ai.decide(2920,null,1320).action==WAIT,"no press after HUD loss");
        for(int sign:new int[]{-1,1}){
            var near=frame(120*sign,true,false,false,false);
            var start=new DuelCombat(true);
            var skill=pair(start,near,near);
            start.completed(1472,skill);
            var hit=change(near,2,3,181,false,false,true);
            var punch=start.decide(2200,hit,1320);
            require(punch.action==PUNCH&&punch.at==hit.punch,"link before second lit skill "+sign);
            start.completed(2276,punch);
            require(start.decide(2380,hit,1320).action==HOLD,"first link survives lit skill");
        }
    }
    private static void continuation(){
        var near=frame(90,false,true,false,false);
        var ai=new DuelCombat(true);
        ai.completed(1525,pair(ai,frame(90,false,false,false,false),near));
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
                    require(next.action==(gap>165?APPROACH:WAIT)&&next.follow==null,
                            "move to a distant marker but never attack blindly");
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
    private static DuelHud practiceFrame(Point me,Point enemy,int hp,int target,boolean available){
        var keys=available?new Point[]{new Point(1033,407)}:new Point[0];
        return new DuelHud(new Point(1131,481),new Point(179,453),null,keys,me,enemy,
                hp,target,.97039473f,false,2,3,0,.97f,FACE,FACE,0);
    }
    private static void closePressure(){
        // Practice 23:46:48.169. Only red remained at +213 ms. Both rings
        // were absent for the impact and the following five captures.
        var near=practiceFrame(new Point(373,485),new Point(378,445),79,101,true);
        var red=practiceFrame(null,new Point(417,441),79,101,false);
        var hit=practiceFrame(null,null,78,85,false);
        var fx=practiceFrame(null,null,79,85,false);
        for(boolean practice:new boolean[]{true,false}){
            var ai=new DuelCombat(practice);
            var cast=pair(ai,near,near);
            require(cast.action==SKILL,"close skill");
            ai.completed(1541,cast);
            require(ai.decide(1754,red,1280).action==WAIT,"wait for impact");
            var punch=ai.decide(2115,hit,1280);
            require(punch.action==PUNCH&&punch.validTarget(hit),"link on two obscured rings at +574 ms");
            ai.completed(2191,punch);
            for(int t:new int[]{2491,2826}){
                var hold=ai.decide(t,fx,1280);
                require(hold.action==HOLD&&hold.at==punch.at,"keep the same pointer through the effect "+t);
                ai.completed(t+hold.duration,hold);
            }
            require(ai.decide(3199,fx,1280).action==WAIT,"no unbounded press after feedback expires");
            require(ai.decide(3560,fx,1280).action==WAIT,"no second blind punch");

            // 23:44:29.048. Two slow captures in a row lost the blue ring.
            var basic=new DuelCombat(practice);
            var start=practiceFrame(new Point(369,381),new Point(369,413),33,185,false);
            var first=pair(basic,start,start);
            require(first.action==PUNCH,"basic opener");
            basic.completed(1476,first);
            int t=1759;
            for(var d:new DuelHud[]{practiceFrame(new Point(362,381),new Point(369,409),33,185,false),
                    practiceFrame(null,new Point(370,417),33,185,false),
                    practiceFrame(null,new Point(421,413),33,185,false)}){
                var next=basic.decide(t,d,1280);
                require(next.action==HOLD&&next.at==first.at,"red still close at "+t);
                basic.completed(t+76,next);
                t+=363;
            }
            require(basic.decide(t,practiceFrame(null,new Point(698,413),33,185,false),1280).action!=HOLD,
                    "stop as red leaves reach");
        }
        for(int mode=0;mode<6;mode++){
            var ai=new DuelCombat(true);
            ai.completed(1541,pair(ai,near,near));
            if(mode==0)ai.decide(1754,null,1280);
            if(mode==1)ai.decide(1754,practiceFrame(null,new Point(698,441),79,101,false),1280);
            var masked=switch(mode){
                case 2 -> practiceFrame(null,null,79,100,false);
                case 3 -> practiceFrame(null,null,70,85,false);
                case 4 -> practiceFrame(null,null,79,101,false);
                default -> hit;
            };
            var result=ai.decide(mode==5?3000:2115,masked,1280);
            require(result.action!=PUNCH&&result.action!=HOLD,"no stale or unsafe follow-up "+mode);
        }
        for(int dir:new int[]{-1,1}){
            var ai=new DuelCombat(true);
            var close=frame(dir*120,true,false,false,false);
            ai.completed(1472,pair(ai,close,close));
            var next=ai.decide(2180,close,1320);
            require(next.action==PUNCH,"both rings in reach even before delayed health feedback");
            ai.completed(2256,next);
            require(ai.decide(2530,close,1320).action==HOLD,"second skill must not cancel the first press");
        }
    }
    private static void scrollGuard(){
        for(int dir:new int[]{-1,1}){
            var approach=frame(dir*340,false,true,false,false);
            var rush=frame(dir*205,false,true,false,false);
            var guard=pair(new DuelCombat(true),approach,rush);
            require(guard.action==SCROLL&&guard.validTarget(rush),"guard before the rush reaches melee");
            require(pair(new DuelCombat(true),rush,rush).action!=SCROLL,"save scroll outside reach");
            var armed=frame(dir*240,true,true,false,false);
            var fast=frame(dir*96,true,true,false,false);
            require(pair(new DuelCombat(true),armed,fast).action==SCROLL,"close rush preempts casting");
            require(pair(new DuelCombat(true),fast,fast).action==SKILL,"prefer ready skill against stationary target");
            var spent=frame(dir*96,false,true,false,false);
            var ai=new DuelCombat(true);
            ai.decide(1000,fast,1320);
            require(ai.decide(1090,spent,1320).action!=SCROLL,"one missing key frame is insufficient");
            require(ai.decide(1190,spent,1320).action==SCROLL,"do not wait 480 ms after two empty captures");
            var defense=new DuelCombat(true);
            defense.decide(1000,approach,1320);
            defense.decide(1160,frame(dir*295,false,false,false,false),1320);
            var recovered=defense.decide(1320,spent,1320);
            require(recovered.action==SCROLL&&recovered.validTarget(spent),"brief scroll flicker during approach");
            defense.completed(1392,recovered);
            require(defense.decide(2350,spent,1320).action!=SCROLL,"no double cast");
            var burst=frame(dir*95,false,true,false,true);
            require(pair(new DuelCombat(true),approach,burst).action==SCROLL,"defend against a close flash");
            var cooling=frame(dir*95,false,false,false,false);
            require(pair(new DuelCombat(true),approach,cooling).action!=SCROLL,"never tap a missing scroll");
        }
    }
    private static void lostRing(){
        for(int sign:new int[]{-1,1}){
            // 23:19:47.425: both rings disappear for six frames after a cast.
            var masked=new DuelCombat(true);
            var opener=frame(sign*373,true,false,false,false);
            var cast=pair(masked,opener,opener);
            require(cast.action==SKILL,"ranged opener for obscured cast");
            masked.completed(1547,cast);
            var blank=new DuelHud(opener.punch,opener.stick,null,new Point[0],null,null,190,190,1,false);
            var step=masked.decide(1752,blank,1320);
            require(step.action==APPROACH&&!step.keepMoving()&&step.duration<=390
                    &&(step.end.x-step.at.x)*sign>0&&step.follow==null,"short pursuit during double occlusion");
            masked.completed(1752+step.duration,step);
            var dealt=new DuelHud(opener.punch,opener.stick,null,new Point[0],null,null,190,180,1,false);
            require(masked.decide(2170,dealt,1320).action==WAIT,"no repeated blind pursuit");
            var close=frame(sign*115,true,false,false,false);
            var link=new DuelCombat(true);
            link.completed(1472,pair(link,close,close));
            require(link.decide(1708,blank,1320).action==WAIT,"no blind punch on a miss");
            var covered=link.decide(1840,dealt,1320);
            require(covered.action==PUNCH&&covered.at==dealt.punch,"close skill damage through double occlusion");
            link.dropped();
            var red=new DuelHud(close.punch,close.stick,null,new Point[0],null,close.enemy,190,180,1,false);
            var follow=link.decide(1910,red,1320);
            require(follow.action==PUNCH&&follow.at==red.punch,"catch a close hit as red reappears");
            var stop=new DuelCombat(true);
            stop.completed(1472,pair(stop,opener,opener));
            require(stop.decide(1700,null,1320).action==WAIT&&stop.decide(1860,blank,1320).action==WAIT
                    &&stop.decide(2000,dealt,1320).action==WAIT,"no pursuit after HUD loss");
            var guard=new DuelCombat(true);
            guard.completed(1472,pair(guard,opener,opener));
            var sub=new DuelHud(opener.punch,opener.stick,null,new Point[0],null,null,190,180,1,false,2,2,0,1,FACE,FACE,0);
            require(guard.decide(1790,sub,1320).action==RETREAT,"substitution cancels obscured skill pursuit");
            var ai=new DuelCombat(true);
            var d=frame(320*sign,true,false,false,false);
            var skill=pair(ai,d,d);
            require(skill.action==SKILL,"grab opener");
            ai.completed(1472,skill);
            var lost=change(d,2,3,172,false,false,false);
            var start=ai.decide(1590,lost,1320);
            require(start.action==APPROACH&&start.keepMoving()&&start.follow==null
                    &&(start.end.x-start.at.x)*sign>0,"immediate move toward missing ring "+sign);
            ai.completed(1666,start);
            var drift=new DuelHud(d.punch,null,null,d.skills,new Point(440+sign*190,380),null,190,172,1,false);
            var adjust=ai.decide(1790,drift,1320);
            require(adjust.action==APPROACH&&adjust.at==start.at&&adjust.end.y>start.end.y,
                    "recompute lane from current blue ring");
            ai.completed(1866,adjust);
            var arrived=new DuelHud(d.punch,d.stick,null,d.skills,new Point(d.enemy.x-sign*65,458),null,190,172,1,false);
            require(ai.decide(1990,arrived,1320).action==WAIT,"release at the remembered position");
            require(ai.decide(2140,drift,1320).action==WAIT,"do not oscillate on a stale position");
            var across=frame(-280*sign,false,false,false,false);
            var refresh=ai.decide(2250,across,1320);
            require(refresh.action!=APPROACH,"fresh ring takes priority");
            var redirect=ai.decide(2390,change(across,2,3,190,false,false,false),1320);
            require(redirect.action==APPROACH&&(redirect.end.x-redirect.at.x)*sign<0,"use new side");
            require(ai.decide(3600,lost,1320).action!=APPROACH,"expire stale coordinates");
            ai.decide(3700,d,1320);
            ai.decide(3820,null,1320);
            ai.decide(3980,lost,1320);
            require(ai.decide(4090,lost,1320).action!=APPROACH,"forget coordinates across HUD loss");
        }
    }
    private static DuelHud lifted(int dx,int dy,int hp){
        var source=frame(dx,true,false,false,false);
        return new DuelHud(source.punch,source.stick,null,source.skills,source.self,new Point(440+dx,450+dy),
                190,hp,1,false,2,3,0,1,FACE,FACE,0,source.cues,DuelPose.State.HIGH);
    }
    private static void airPunch(){
        for(int sign:new int[]{-1,1}){
            var ai=new DuelCombat(true);
            var near=frame(sign*112,true,false,false,false);
            var skill=pair(ai,near,near);
            require(skill.action==SKILL,"start with skill");
            ai.completed(1472,skill);
            var launch=lifted(sign*118,26,183);
            var punch=ai.decide(1720,launch,1320);
            require(punch.action==PUNCH&&punch.at==launch.punch&&ai.trace().contains("cast=juggle"),
                    "punch a close launch without waiting for descent");
            ai.completed(1796,punch);
            // Practice 23:35:45.833: a 35 x 48 offset used to break the punch into a chase.
            var first=ai.decide(1825,lifted(sign*35,48,180),1320);
            require(first.action==HOLD&&first.at==punch.at,"close height cue does not displace held punch");
            ai.completed(1901,first);
            var flash=new DuelHud(near.punch,near.stick,null,new Point[0],null,null,190,176,1,false);
            var hidden=ai.decide(1970,flash,1320);
            require(hidden.action==HOLD&&hidden.at==punch.at,"launch flash bridges both markers");
            ai.completed(2046,hidden);
            var follow=ai.decide(2120,lifted(sign*21,12,175),1320);
            require(follow.action==HOLD&&follow.at==punch.at,"stay pressed at 21 x 12");
            ai.completed(2196,follow);
            var redGone=change(near,2,3,175,false,false,false);
            var missing=ai.decide(2250,redGone,1320);
            require(missing.action==HOLD&&missing.at==punch.at,"one missing red frame cannot cancel a juggle");
            ai.completed(2326,missing);
            var drift=ai.decide(2380,lifted(-sign*18,16,172),1320);
            require(drift.action==HOLD,"tolerate overlap jitter");
            ai.completed(2456,drift);
            var far=ai.decide(2510,lifted(sign*249,14,170),1320);
            require(far.action==AIR_CHASE&&far.follow==null,"release and chase when knocked out of reach");
            ai.completed(2586,far);
            var next=ai.decide(2640,lifted(sign*134,22,169),1320);
            require(next.action==PUNCH,"punch on arrival even if height is still high");
            ai.completed(2716,next);
            var down=change(near,2,3,169,false,true,true);
            require(ai.decide(2800,down,1320).action==RETREAT,"knockdown preempts punch");

            var safety=new DuelCombat(true);
            safety.completed(1472,pair(safety,near,near));
            require(safety.decide(1720,lifted(sign*105,22,190),1320).action==WAIT,"do not punch a missed skill");
            var land=safety.decide(1830,lifted(sign*110,22,184),1320);
            require(land.action==PUNCH,"resume on first hit");
            safety.completed(1906,land);
            require(safety.decide(2000,null,1320).action==WAIT,"no held gesture through HUD loss");
            require(safety.decide(2160,flash,1320).action==WAIT,"no blind restart");
        }
    }
    private static DuelHud volley(Point me,Point enemy,int own,int hp,long digits,boolean red,boolean ready,
                                  DuelPose.State pose){
        var d=frame(100,ready,false,red,false);
        return new DuelHud(d.punch,d.stick,null,d.skills,me,enemy,own,hp,1,false,2,3,digits,1,FACE,FACE,0,d.cues,pose);
    }
    private static DuelCombat delayedHits(boolean ready){
        var ai=new DuelCombat(true);
        var close=frame(100,false,true,false,false);
        ai.decide(1000,close,1320);
        ai.completed(1472,new DuelCombat.Command(SUMMON,close.cues.summon,null,112));
        for(int i=0;i<3;i++){
            var fx=volley(null,null,156,184-2*i,0xffL<<(8*i),false,ready,DuelPose.State.UNKNOWN);
            require(ai.decide(3200+i*170,fx,1320).action==WAIT,"no input without a measured pair "+i);
        }
        return ai;
    }
    private static void pursuit(){
        var high=DuelPose.State.HIGH;
        var low=DuelPose.State.VISIBLE;
        var unknown=DuelPose.State.UNKNOWN;
        // Delayed summon, periodic red tick and obscured feet from the practice recording.
        var ai=delayedHits(false);
        var start=ai.decide(3690,volley(new Point(872,373),new Point(745,461),155,179,0xff000000L,true,false,low),1280);
        require(start.action==AIR_CHASE&&start.end.x<start.at.x&&start.end.y>start.at.y,"track left and down through tick");
        ai.completed(3766,start);
        var red=volley(null,new Point(727,465),155,177,0xffL,false,false,low);
        var adjust=ai.decide(3870,red,1280);
        require(adjust.action==AIR_CHASE&&!adjust.keepMoving()&&adjust.follow==null,"one step during flash");
        ai.completed(3980,adjust);
        require(ai.decide(4010,red,1280).action==WAIT,"no repeated blind steering");
        var near=volley(new Point(841,433),new Point(649,457),155,175,0xff00L,true,false,high);
        var step=ai.decide(4210,near,1280);
        require(step.action==AIR_CHASE&&step.end.x<step.at.x&&step.follow!=null
                &&step.follow.action==PUNCH&&step.follow.validTarget(near),"buffer punch before descent");
        ai.completed(4210+step.duration,step);
        ai.completed(4210+step.duration+step.follow.duration,step.follow);
        require(ai.decide(4490,volley(new Point(809,453),new Point(673,457),155,175,0xff00L,true,false,high),1280)
                .action==HOLD,"hold on first close airborne frame");
        var hit=volley(new Point(809,453),new Point(673,457),144,173,0xff0000L,true,false,high);
        require(ai.decide(4660,hit,1280).action!=HOLD,"true bar loss interrupts");
        for(int sign:new int[]{1,-1}){
            Point me=new Point(640,425),foe=new Point(640+sign*450,369);
            ai=delayedHits(true);
            var far=volley(me,foe,156,178,0xff000000L,false,true,high);
            var follow=ai.decide(3710,far,1280);
            require(follow.action==AIR_CHASE&&follow.keepMoving()&&(follow.end.x-follow.at.x)*sign>0,
                    "first high frame pursues without spending skill");
            ai.completed(3786,follow);
            var obscured=volley(me,null,156,175,0xff00L,false,true,unknown);
            var push=ai.decide(3970,obscured,1280);
            require(push.action==APPROACH&&(push.end.x-push.at.x)*sign>0,"continue toward wall");
            ai.completed(4046,push);
            var more=volley(me,null,156,168,0xffL,false,true,unknown);
            ai.decide(4590,more,1280);
            require(ai.decide(5110,more,1280).action==APPROACH,"wall hit extends position beyond 1250 ms");
            require(ai.decide(6150,more,1280).action!=APPROACH,"static digits cannot extend forever");
            ai=delayedHits(true);
            var mid=volley(me,new Point(me.x+sign*315,421),156,176,0xff000000L,false,true,low);
            var cast=ai.decide(3720,mid,1280);
            if(sign<0){
                require(cast.action==AIR_CHASE&&cast.end.x<cast.at.x,"face the new side before casting");
                ai.completed(3796,cast);
                cast=ai.decide(3890,mid,1280);
            }
            require(cast.action==SKILL&&cast.validTarget(mid),"catch mid-range summon with skill");
            ai.completed(3962,cast);
            var close=volley(me,new Point(me.x+sign*125,418),156,173,0xff00L,false,true,high);
            require(ai.decide(4220,close,1280).action==PUNCH,"close launch after skill");
            ai=delayedHits(false);
            var wall=volley(new Point(640+sign*164,390),foe,156,176,0xff000000L,false,false,high);
            var advance=ai.decide(3710,wall,1280);
            ai.completed(3786,advance);
            var reached=volley(new Point(foe.x-sign*102,381),null,156,171,0xff00L,false,false,unknown);
            var finish=ai.decide(3970,reached,1280);
            require(finish.action==PUNCH&&finish.validTarget(reached),"new hit at wall and measured arrival");
            ai.completed(4046,finish);
            require(ai.decide(4150,reached,1280).action!=PUNCH,"no second blind press");
        }
        ai=delayedHits(false);
        require(ai.decide(3710,null,1280).action==WAIT,"drop all combo inputs on HUD loss");
        var still=volley(near.enemy,near.self,156,180,0xff00L,false,false,high);
        ai.decide(3890,still,1280);
        require(ai.decide(4060,still,1280).action==WAIT,"do not recover old combo from static number");
        ai=delayedHits(false);
        var prone=volley(near.self,near.enemy,156,180,0xff0000L,false,false,DuelPose.State.DOWN);
        require(ai.decide(4160,prone,1280).action==RETREAT,"stop chasing a protected landing");
        ai=new DuelCombat(true);
        for(int i=0;i<10;i++){
            var jitter=volley(still.self,still.enemy,156,180+(i%2)*2,i%2==0?0xff:0xff00,false,false,high);
            require(ai.decide(2000+i*180,jitter,1280).action==WAIT,"reject flickering bar "+i);
        }
    }
    private static void airTiming(){
        for(int sign:new int[]{-1,1}){
            var ai=new DuelCombat(true);
            var d=frame(sign*165,true,false,false,false);
            ai.completed(1472,pair(ai,d,d));
            var far=new DuelHud(d.punch,d.stick,null,new Point[0],d.self,
                    new Point(440+sign*191,499),190,184,1,false);
            var step=ai.decide(1750,far,1320);
            require(step.action==CHASE&&!step.keepMoving()&&step.follow==null,"short diagonal catch");
            ai.completed(1750+step.duration,step);
            var masked=new DuelHud(d.punch,d.stick,null,new Point[0],null,
                    new Point(440+sign*174,504),190,163,1,false);
            var correction=ai.decide(2098,masked,1320);
            require(correction.action==AIR_CHASE&&correction.duration==95&&correction.follow==null
                    &&(correction.end.x-correction.at.x)*sign>0,"correct on the hit before HIGH");
            ai.completed(2193,correction);
            var high=new DuelHud(d.punch,d.stick,null,d.skills,null,masked.enemy,
                    190,163,1,false,2,3,0,1,FACE,FACE,0,d.cues,DuelPose.State.HIGH);
            require(ai.decide(2459,high,1320).action==WAIT,"one correction without blue");
            var low=change(frame(115*sign,true,false,false,false),2,3,163,false,false,true);
            var catchUp=ai.decide(2810,low,1320);
            require(catchUp.action==PUNCH&&ai.trace().contains("cast=landing"),
                    "catch first low frame at 351 ms without spending a skill");
        }
    }
    private static void enemySubTimer(){
        for(int mode=0;mode<4;mode++){
            var ai=new DuelCombat(true);
            var near=frame(95,false,false,false,false);
            ai.completed(1476,pair(ai,near,near));
            var after=change(near,2,2,180,true,false,true);
            ai.decide(1800,after,1320);
            require(ai.trace().contains("enemySubMs=15000"),"start from observed opponent substitution");
            for(int t=3800;t<16000;t+=2000)ai.decide(t,after,1320);
            var last=change(frame(95,mode==1,false,false,false),2,2,180,true,false,true);
            ai.decide(16400,last,1320);
            var strike=ai.decide(16650,last,1320);
            require(strike.action==(mode==1?SKILL:PUNCH),"attack before deadline "+mode+" "+strike.action);
            if(mode!=2)ai.completed(16650+strike.duration,strike);
            if(mode==3){
                var second=change(near,2,1,170,true,false,true);
                ai.decide(16780,second,1320);
                ai.decide(16800,second,1320);
                require(ai.trace().contains("enemySubMs=14980"),"restart on second substitution");
                continue;
            }
            var exit=ai.decide(16800,last,1320);
            if(mode==2){
                require(exit.action!=RETREAT,"idle deadline does not force a retreat");
                continue;
            }
            require(exit.action==RETREAT&&exit.keepMoving()&&exit.end.x<exit.at.x&&exit.follow==null
                    &&ai.trace().contains("warning=subtimer"),"break pressure at 15 seconds "+mode);
            ai.completed(16876,exit);
            require(ai.decide(17150,last,1320)==exit,"stay on the same pointer");
            require(!ai.trace().contains("enemySubMs="),"one-shot timeout");
        }
    }
    private static void safety(){
        var calm=frame(95,false,false,false,false);
        var danger=frame(95,false,true,false,true);
        var damaged=frame(95,false,true,true,false);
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
        var current=frame(100,false,true,false,false);
        var first=pair(ai,frame(100,false,false,false,false),current);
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
        var learned=new DuelCombat(true,saved);
        var after=pair(learned,a,b);
        require(saved.samples()==24&&after.action==RETREAT,"learned position choice "+after.action);
        learned.completed(1400+after.duration,after);
        for(int t=1780;t<=2780;t+=250){
            var chase=learned.decide(t,b,1320);
            require(chase.action==(t==1780?TURN:MOVE)&&chase.end.x>chase.at.x,
                    "face the opponent then keep pursuing after learned retreat "+t+" "+chase.action);
            learned.completed(t+chase.duration,chase);
        }
        var contact=frame(96,false,false,false,false);
        require(learned.decide(3010,contact,1320).action==PUNCH,"pursuit ends in attack");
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
        var ai=new DuelCombat(true);
        var low=frame(152,true,false,false,false);
        var high=new DuelHud(low.punch,low.stick,low.substitute,low.skills,low.self,low.enemy,
                190,190,1,false,2,3,0,1,FACE,FACE,0,low.cues,DuelPose.State.HIGH);
        require(pair(ai,low,high).action==WAIT,"hold skill above reach");
        require(ai.decide(1550,low,1320).action==WAIT,"ignore false descent");
        require(ai.decide(1710,low,1320).action==SKILL,"cast on confirmed descent");
        var fx=new DuelState();
        var redAura=new DuelHud.Cues(null,null,true,false,0,.94f,-1,-1,0,DuelHud.Effect.NONE,null,true);
        var aura=new DuelHud(low.punch,low.stick,low.substitute,new Point[0],null,null,
                190,190,1,false,2,3,0,1,FACE,FACE,0,redAura);
        require(!fx.observeCast(1000,aura,false,false),"red alone cannot prove own cast");
        fx.cast(1000,low.skills[0]);
        require(fx.observeCast(1300,aura,false,false),"own red startup after key darkens");
        require(!fx.observeCast(1800,aura,false,false),"unconfirmed startup expires");
        require(fx.observeCast(1850,aura,false,true),"confirmed skill effect");
        require(!fx.observeCast(1900,aura,true,true)&&!fx.observeCast(1950,aura,false,true),
                "interrupt clears ownership");
        var caster=new DuelCombat(true);
        var action=pair(caster,low,low);
        require(action.action==SKILL,"skill effect setup");
        caster.completed(1472,action);
        require(caster.decide(1700,aura,1320).action!=SUBSTITUTE&&caster.trace().contains("ownVisual=true"),
                "own aura does not trigger substitution");
        var impactAura=new DuelHud(low.punch,low.stick,low.substitute,new Point[0],null,null,
                179,190,1,false,2,3,0,1,FACE,FACE,0,redAura);
        require(caster.decide(1890,impactAura,1320).action==SUBSTITUTE,"real hit during own effect");
        var posture=new DuelState();
        var flare=new DuelHud(low.punch,low.stick,null,low.skills,new Point(829,469),new Point(386,385),
                185,169,1,false);
        var previous=new Point(960,453);
        require(posture.rejectJump(1400,flare,previous,1000,1100),"reject isolated red flash");
        require(!posture.rejectJump(1700,flare,previous,1000,1100),"accept confirmed crossing");
        var overlap=new DuelHud(low.punch,low.stick,null,low.skills,new Point(906,437),new Point(913,453),
                185,164,1,false);
        var cast=new DuelCombat.Command(SKILL,low.skills[0],null,72);
        require(DuelCast.prepare(1500,posture,overlap,cast,low.stick,false)&&cast.aimTo==null,
                "overlap does not aim downward");
        posture.observeEnemy(1600,DuelPose.State.HIGH,false,false);
        require(!DuelCast.prepare(1610,posture,low,cast,low.stick,false),"reject cast at airborne enemy");
        var combo=new DuelCombat(true);
        var start=frame(50,false,false,false,false);
        var punch=pair(combo,start,start);
        require(punch.action==PUNCH,"outgoing damage setup");
        combo.completed(1500,punch);
        var numbers=new DuelHud(start.punch,start.stick,start.substitute,start.skills,null,new Point(299,453),
                190,190,1,false,2,3,0,1,FACE,FACE,0,new DuelHud.Cues(null,null,true,false));
        require(combo.decide(1800,numbers,1320).action!=SUBSTITUTE,"damage text over hidden blue");
        var damagedBar=new DuelHud(start.punch,start.stick,start.substitute,start.skills,null,start.enemy,
                180,190,1,false,2,3,0,1,FACE,FACE,0,numbers.cues);
        require(combo.decide(2050,damagedBar,1320).action==SUBSTITUTE,"actual hit interrupts combo");
        var recovery=new DuelCombat(true);
        var air=new DuelHud(low.punch,low.stick,null,low.skills,low.self,low.enemy,
                170,190,1,false,2,3,0,1,FACE,FACE,0,new DuelHud.Cues(null,null,true,false,0,1));
        var ground=new DuelHud(low.punch,low.stick,null,low.skills,low.self,low.enemy,
                170,190,1,false,2,3,0,1,FACE,FACE,0,low.cues);
        var detection=new DuelLaunch();
        var uncertain=new DuelHud(low.punch,low.stick,null,low.skills,low.self,low.enemy,
                170,190,1,false,2,3,0,1,FACE,FACE,0,new DuelHud.Cues(null,null,true,false,0,.72f));
        require(!detection.update(1000,uncertain,true,true,false),"single ambiguous impact");
        require(detection.update(1200,uncertain,false,false,false),"confirmed lift");
        var masked=new DuelHud(low.punch,low.stick,null,low.skills,null,low.enemy,170,190,1,false);
        require(detection.update(1600,masked,false,false,false)&&detection.update(2000,masked,false,false,false),
                "occlusion during flight");
        require(!detection.update(2200,ground,false,false,false),"clear landing");
        require(!detection.update(2400,air,false,false,false),"digits without health loss");
        var standing=new DuelLaunch();
        var upright=new DuelHud(low.punch,low.stick,null,low.skills,low.self,low.enemy,
                190,190,1,false,2,3,0,1,FACE,FACE,0,new DuelHud.Cues(null,null,false,false,0,.71f));
        standing.update(1000,upright,false,false,false);
        require(!standing.update(1200,uncertain,true,true,false)&&!standing.pending()
                &&!standing.update(1400,uncertain,true,true,false),"grounded hits with unchanged posture");
        var moving=new DuelLaunch();
        moving.update(1000,upright,false,false,false);
        var pushed=new DuelHud(low.punch,low.stick,null,low.skills,new Point(320,450),low.enemy,
                170,190,1,false,2,3,0,1,FACE,FACE,0,uncertain.cues);
        require(!moving.update(1200,pushed,true,true,false)&&moving.update(1350,pushed,false,false,false),
                "knockback when pre-hit stance already scored high");
        var highText=new DuelHud.Cues(null,null,false,false,0,0,-1,-1,0,DuelHud.Effect.NONE,null,false,true);
        var covered=new DuelHud(low.punch,low.stick,null,low.skills,null,null,
                160,190,1,false,2,3,0,1,FACE,FACE,0,highText);
        var blocked=new DuelLaunch();
        require(!blocked.update(1000,covered,false,false,false),"digits without a hit");
        require(!blocked.update(1100,covered,true,true,false),"single obscured hit");
        require(!blocked.update(1200,covered,true,true,false)&&blocked.update(1300,covered,false,false,false),
                "repeated hits under elevated damage numbers");
        require(blocked.update(1400,ground,false,false,false),"one obscured landing frame");
        require(!blocked.update(1650,ground,false,false,false),"landing after text clears");
        var groundedHit=new DuelCombat(true);
        groundedHit.decide(1000,upright,1320);
        groundedHit.decide(1200,uncertain,1320);
        require(!groundedHit.waitNote().contains("我方被击飞"),"hit stayed grounded");
        var response=groundedHit.decide(1460,ground,1320);
        require(response.action==SKILL||response.action==PUNCH||response.action==TURN,
                "resume after ordinary hit: "+response.action);
        recovery.decide(1000,low,1320);
        require(recovery.decide(1250,air,1320).action==WAIT,"no steering while airborne");
        require(recovery.waitNote().startsWith("受击"),"one hit is not a launch");
        require(recovery.decide(1390,air,1320).action==WAIT&&recovery.waitNote().contains("我方被击飞"),"sustained lift");
        var walk=recovery.decide(1560,ground,1320);
        require(walk.action==RETREAT&&walk.keepMoving(),"walk on first grounded frame");
        for(int t=1560;t<2400;t+=180){
            recovery.completed(t+walk.duration,walk);
            if(t+180<2410)require(recovery.decide(t+180,ground,1320)==walk,"same recovery pointer");
        }
        require(recovery.decide(2480,ground,1320)!=walk,"finish recovery walk");
        for(int dir:new int[]{-1,1}){
            var turnAI=new DuelCombat(true);
            var before=frame(120*dir,true,false,false,false);
            turnAI.completed(1472,pair(turnAI,before,before));
            var flying=new DuelHud(low.punch,low.stick,null,low.skills,low.self,new Point(440-dir*192,460),
                    190,178,1,false,2,3,0,1,FACE,FACE,0,low.cues,DuelPose.State.HIGH);
            var reverse=turnAI.decide(1740,flying,1320);
            require(reverse.action==TURN&&(reverse.end.x-reverse.at.x)*dir<0,"turn across airborne target");
            turnAI.completed(1850,reverse);
            var chase=turnAI.decide(1980,flying,1320);
            require(chase.action==AIR_CHASE&&chase.keepMoving()&&chase.follow==null
                    &&(chase.end.x-chase.at.x)*dir<0,"chase high crossover without wasting skill");
            turnAI.completed(2056,chase);
            var close=frame(-dir*105,true,false,false,false);
            var landing=change(close,2,3,176,true,false,true);
            var firstLow=turnAI.decide(2140,landing,1320);
            require(firstLow.action==PUNCH,"catch on first low frame after crossing");
            turnAI.completed(2216,firstLow);
            require(turnAI.decide(2280,landing,1320).action==HOLD,"continue on confirmed descent");
        }
        var timer=new DuelCombat.Timing();
        timer.seen(1000);timer.seen(1300);
        require(timer.remaining(1400)==-1,"ignore duplicate effect");
        timer.seen(9000);
        require(timer.near(16300)&&timer.remaining(16300)==700,"predict next cast");
        require(!timer.near(13000)&&!timer.near(20000),"bounded prediction");
        timer.reset();require(!timer.near(17000),"forget previous fighter");
        var windup=new DuelHud(low.punch,low.stick,low.substitute,low.skills,low.self,new Point(785,460),
                190,190,1,false,2,3,0,1,FACE,FACE,0,new DuelHud.Cues(null,null,false,false,0,0,-1,-1,8));
        var dodge=new DuelCombat(true);
        dodge.decide(1000,frame(350,true,false,false,false),1320);
        dodge.decide(1200,frame(350,true,false,false,false),1320);
        var slide=dodge.decide(1360,windup,1320);
        require(slide.action==RETREAT&&slide.keepMoving(),"evade enemy startup before trail");
        dodge.completed(1436,slide);
        require(dodge.decide(1700,windup,1320)==slide,"do not release between dodge frames");
        dodge.completed(1776,slide);
        var longer=dodge.decide(2070,windup,1320);
        require(longer.action==RETREAT&&longer.keepMoving()&&longer.at==slide.at
                &&longer.end.x<longer.at.x&&longer.end.y<longer.at.y,"continue diagonally past 620 ms");
        dodge.completed(2146,longer);
        require(dodge.decide(2290,windup,1320)==longer,"sustain the longer dodge");
        dodge.completed(2366,longer);
        require(dodge.decide(2420,windup,1320)!=longer,"end the dodge on time");
        for(int sign:new int[]{1,-1}){
            var stalled=new DuelCombat(true);
            var startWall=guardFrame(sign<0?384:896,441,sign<0?319:961,441,false);
            stalled.decide(1000,startWall,1280);
            stalled.decide(1200,startWall,1280);
            int wallX=sign<0?384:896;
            var atEdge=guardFrame(wallX,441,-1,-1,false);
            stalled.decide(1310,atEdge,1280);
            var push=stalled.decide(1600,atEdge,1280);
            require(push.action==SEARCH&&(push.end.x-push.at.x)*sign>0,"outward search setup "+push.action);
            stalled.completed(1676,push);
            require(stalled.decide(2220,guardFrame(wallX-11*sign,441,-1,-1,false),1280).action==WAIT,"release at stalled edge");
            var reverseSearch=stalled.decide(2540,atEdge,1280);
            require(reverseSearch.action==SEARCH&&(reverseSearch.end.x-reverseSearch.at.x)*sign<0,
                    "turn away from soft wall after jitter");
            var search=new DuelCombat(true);
            var visible=frame(sign*65,false,false,false,false);
            var hidden=change(visible,2,3,190,false,false,false);
            search.decide(1000,visible,1320);
            search.decide(1200,visible,1320);
            search.decide(1310,hidden,1320);
            var first=search.decide(1600,hidden,1320);
            require(first.action==SEARCH&&first.keepMoving()&&(first.end.x-first.at.x)*sign>0,"scan last side first");
            search.completed(1676,first);
            var again=search.decide(1820,hidden,1320);
            require(again.action==SEARCH&&again.at==first.at&&again.end.x==first.end.x,"no pause while searching");
            search.completed(1896,again);
            var other=search.decide(2050,hidden,1320);
            require(other.action==SEARCH&&other.keepMoving()&&other.at==first.at
                    &&(other.end.x-other.at.x)*sign>0,"no timed reversal while blind");
            search.completed(2126,other);
            require(search.decide(2260,hidden,1320).action==WAIT,"release after short pass");
            require(search.decide(2440,hidden,1320).action==WAIT,"pause survives idle frames");
            var resumed=search.decide(2600,hidden,1320);
            require(resumed.action==SEARCH&&(resumed.end.x-resumed.at.x)*sign>0,"resume without reversing");
            search.completed(2676,resumed);
            var wall=searchingAt(sign>0?950:365);
            if(sign>0)search.decide(3310,searchingAt(695),1320);
            require(search.decide(3380,wall,1320).action==WAIT,"release at wall");
            require(search.decide(3590,searchingAt(sign>0?925:390),1320).action==WAIT,"ignore edge jitter");
            search.decide(3650,wall,1320);
            var inward=search.decide(4000,wall,1320);
            require(inward.action==SEARCH&&(inward.end.x-inward.at.x)*sign<0,"turn inward after pause");
            search.completed(4076,inward);
            require(search.decide(6500,hidden,1320).action==WAIT,"slow frame still releases stick");
            require(search.decide(6680,visible,1320).action!=SEARCH,"stop scanning on red ring");
        }
        pressure();protectionDistance();resources();maskedCounter();skillFollow();continuation();closePressure();scrollGuard();lostRing();airPunch();airTiming();pursuit();enemySubTimer();safety();feedback();spacing();migrate();
        System.out.println(count+" AI checks passed");
    }
}
