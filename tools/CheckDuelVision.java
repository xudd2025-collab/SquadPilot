package cn.local.squadpilot;

import java.io.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.EnumMap;
import javax.imageio.ImageIO;
import static cn.local.squadpilot.DuelVision.Kind.*;
import static cn.local.squadpilot.DuelCombat.Action.*;

public final class CheckDuelVision {
    private final DuelVision vision;
    private final GlyphFinder finder;
    private static int count;
    private static final int[][] SIZES={{1440,663},{1320,608},{1280,590},{960,442},{1280,720},{960,720},{1440,620}};
    private CheckDuelVision() throws IOException{
        vision=new DuelVision(new FileInputStream("app/src/main/assets/duel.csv"));
        finder=new GlyphFinder(new FileInputStream("app/src/main/assets/probes.csv"));
    }
    static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);count++;}
    static BufferedImage read(String name)throws IOException{
        return ImageIO.read(new File(".local/checks/"+name+".png"));
    }
    static BufferedImage resize(BufferedImage src,int w,int h){
        double s=Math.min((double)w/src.getWidth(),(double)h/src.getHeight());
        int dw=(int)Math.round(src.getWidth()*s),dh=(int)Math.round(src.getHeight()*s);
        BufferedImage dst=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src,(w-dw)/2,(h-dh)/2,dw,dh,null);g.dispose();
        return dst;
    }
    static int[] pixels(BufferedImage src,int w,int h){
        return resize(src,w,h).getRGB(0,0,w,h,null,0,w);
    }
    private void scene(String name,DuelVision.Kind k,int x,int y)throws IOException{
        BufferedImage src=read("duel_"+name);
        for(int[] dims:SIZES){
            int w=dims[0],h=dims[1];
            int[] p=pixels(src,w,h);
            boolean setup=k.ordinal()>=GEAR.ordinal()&&k.ordinal()<=EMPTY.ordinal();
            var got=vision.inspect(p,w,h,setup,k==RESULT,k==GEAR);
            String tag=name+" "+w+"x"+h+" "+got;
            require(got.kind==k,tag);
            float scale=Math.min(w/1320f,h/608f);
            if(x!=0)require(Math.hypot(got.x-w*.5-(x-660)*scale,got.y-h*.5-(y-304)*scale)<9,tag+" wrong position");
            if(k==GEAR){
                var result=finder.find(p,w,h);
                require(result.village()&&!result.duelAmbiguous&&result.duel!=null,tag+" map");
                require(vision.inspect(p,w,h,true,false,false).kind==NONE,tag+" unsafe gear");
            }
            require(DuelHud.inspect(p,w,h)==null,tag+" combat false positive");
        }
    }
    private void settings()throws IOException{
        for(int[] dims:SIZES){
            int w=dims[0],h=dims[1];
            for(String name:new String[]{"duel_practice","duel_p8","duel152_current","duelmatch_042","observe152_006","duel_home"}){
                boolean expected=name.equals("duel_practice")||name.equals("duel_p8")||name.equals("duel152_current");
                require(vision.practice(pixels(read(name),w,h),w,h)==expected,"practice "+w+"x"+h+" "+name);
            }
        }
        scene("start",GEAR,101,128);scene("home",GEAR,101,128);
        scene("current",TAB,319,294);scene("settings",TAB,319,309);
        scene("advanced",LIST,725,478);
        for(int i=1;i<6;i++)scene("scroll"+i,LIST,725,478);
        scene("before",CHECKED,1006,437);scene("off",EMPTY,1040,92);
        scene("lobby",NONE,0,0);scene("match_start",NONE,0,0);
        scene("menu",NINJA,386,535);scene("entry",START,1233,514);scene("end",RESULT,0,0);
        var image=resize(read("duel_off"),1320,608);
        Graphics2D g=image.createGraphics();
        g.setColor(Color.GRAY);g.fillRect(989,421,34,33);g.dispose();
        var scene=vision.inspect(pixels(image,1320,608),1320,608,true,false,false);
        require(scene.kind==UNKNOWN_BOX,"occluded box "+scene);
        image=resize(read("duel_before"),1320,608);
        g=image.createGraphics();
        g.copyArea(730,416,310,42,0,-183);
        g.dispose();
        require(vision.inspect(pixels(image,1320,608),1320,608,true,false,false).kind==UNKNOWN_BOX,"duplicate option");
        g=image.createGraphics();
        g.setColor(Color.GRAY);g.fillRect(730,416,310,42);g.dispose();
        scene=vision.inspect(pixels(image,1320,608),1320,608,true,false,false);
        require(scene.kind==CHECKED&&Math.abs(scene.y-254)<4,"scroll offset "+scene);
        image=resize(read("duel_entry"),1320,608);
        g=image.createGraphics();g.setColor(Color.BLACK);g.fillRect(188,116,20,158);g.dispose();
        require(vision.inspect(pixels(image,1320,608),1320,608,false,false,false).kind!=START,"solo not selected");
    }
    private void scrollRegression()throws IOException{
        BufferedImage above=read("duel151_cutoff"),visible=read("duel151_more"),earlier=read("duel_scroll5");
        for(int[] dims:SIZES){
            int w=dims[0],h=dims[1];
            var a=vision.inspect(pixels(earlier,w,h),w,h,true,false,false);
            var b=vision.inspect(pixels(above,w,h),w,h,true,false,false);
            var c=vision.inspect(pixels(visible,w,h),w,h,true,false,false);
            require(a.kind==LIST&&a.sectionY<0&&!a.sameList(b),"previous view "+w);
            require(b.kind==LIST&&b.sectionY>0&&b.sameList(b),"PVE landmark "+w+" "+b);
            require(c.kind==EMPTY,"unchecked after scrolling "+w+" "+c);
            var flow=new DuelFlow();
            flow.next(100,a,false,null,w);
            var longStep=flow.next(600,a,false,null,w);
            flow.next(2200,b,false,null,w);
            var shortStep=flow.next(2800,b,false,null,w);
            require(shortStep.action==DuelFlow.Action.SWIPE&&shortStep.endY<shortStep.y
                    &&shortStep.endY>longStep.endY,"approach section "+w);
            require(flow.next(4400,c,false,null,w).action==DuelFlow.Action.WAIT,"recheck off "+w);
            require(flow.next(4900,c,false,null,w).action==DuelFlow.Action.CLOSE,"don't toggle "+w);
        }
    }
    private static boolean near(DuelHud.Point a,int x,int y,int w,int h){
        float scale=Math.min(w/1320f,h/608f);
        return a!=null&&Math.hypot(a.x-w*.5-(x-660)*scale,a.y-h*.5-(y-304)*scale)<13;
    }
    private static void buttons()throws IOException{
        BufferedImage base=resize(read("duel_p8"),1320,608);
        BufferedImage moved=resize(base,1320,608);
        Graphics2D g=moved.createGraphics();
        g.setColor(Color.GRAY);
        g.fillRect(887,299,370,309);g.fillRect(100,382,167,170);
        g.drawImage(base.getSubimage(102,382,167,170),161,357,null);
        g.drawImage(base.getSubimage(1103,436,140,132),1068,414,null);
        g.drawImage(base.getSubimage(1126,311,103,105),1101,267,null);
        g.drawImage(base.getSubimage(1020,378,87,85),963,344,null);
        g.drawImage(base.getSubimage(1007,497,87,85),959,510,null);
        g.drawImage(base.getSubimage(889,497,99,96),812,477,null);
        g.dispose();
        for(boolean shift:new boolean[]{false,true})for(int[] dims:SIZES){
            int w=dims[0],h=dims[1];
            DuelHud hud=DuelHud.inspect(pixels(shift?moved:base,w,h),w,h);
            String tag=w+"x"+h+" shift="+shift+" "+hud;
            require(hud!=null,tag);
            require(near(hud.punch,shift?1135:1170,shift?478:500,w,h),"punch "+tag);
            require(near(hud.stick,shift?243:184,shift?440:465,w,h),"stick "+tag);
            require(near(hud.substitute,shift?860:937,shift?520:540,w,h),"sub "+tag);
            require(hud.skills.length==2,"exclude even a fully charged ultimate "+tag);
            require(near(hud.skills[0],shift?1009:1066,shift?386:420,w,h),"skill 1 "+tag);
            require(near(hud.skills[1],shift?1004:1052,shift?553:540,w,h),"skill 2 "+tag);
            for(var key:hud.skills)require(hud.ordinary(key),"ordinary "+tag);
            require(near(hud.self,463,453,w,h)&&near(hud.enemy,584,494,w,h),tag);
        }
        for(String file:new String[]{"raid_f1_021","harvest_042","duel_train_exit","wealth_lobby","duelmatch_200","duelmatch_033"}){
            require(DuelHud.inspect(pixels(read(file),1440,663),1440,663)==null,"not a duel "+file);
        }
        for(String file:new String[]{"duelmatch_031","duelmatch_032","trainer_007"}){
            DuelHud hud=DuelHud.inspect(pixels(read(file),1440,663),1440,663);
            require(hud!=null&&hud.enemy==null,"false enemy "+file+" "+hud);
        }
    }
    private void replay()throws IOException{
        var flow=CheckDuelFlow.queued(true);
        var actions=new EnumMap<DuelCombat.Action,Integer>(DuelCombat.Action.class);
        int read=0;
        DuelHud.Tracker tracker=new DuelHud.Tracker();
        for(int i=0;i<=220;i++){
            int w=1440,h=663;
            int[] p=pixels(read(String.format("duelmatch_%03d",i)),w,h);
            DuelHud hud=tracker.inspectFrame(p,w,h);
            var screen=hud==null?vision.inspect(p,w,h,false,true,false):DuelVision.NONE;
            var step=flow.next(13000L+i*910,screen,false,hud,w);
            if(hud!=null)read++;
            if(i==36||i==45)require(step.command!=null&&step.command.action==SUBSTITUTE,
                    "red damage should preempt an attack at "+i);
            if(i==46||i==55)require(step.command==null||step.command.action==RETREAT,
                    "no counter into an ongoing attack at "+i);
            if(i==63){
                require(hud.pose==DuelPose.State.HIGH&&step.command!=null&&step.command.action==TURN
                        &&step.command.end.x>step.command.at.x,"face airborne opponent without wasting skill");
            }
            if(i==154){
                require(step.command!=null&&step.command.action==SKILL&&hud.ordinary(step.command.at),
                        "ranged opener / empty substitution reserve "+i);
                require(hud.rightCharges==0&&hud.substitute==null,"rebuild reserve");
            }
            if(i<23||i>=202)require(step.command==null,"unsafe "+i);
            require(step.action!=DuelFlow.Action.START,"requeued");
            if(step.command!=null){
                flow.executed(13000L+i*910+step.command.duration,step.command);
                var a=step.command.action;
                if(a==SUBSTITUTE&&step.command.follow!=null&&step.command.follow.validTarget(hud))
                    flow.executed(13000L+i*910+DuelCombat.LANDING_MS+step.command.follow.duration,step.command.follow);
                actions.merge(a,1,Integer::sum);
                checkSupport(hud,step.command,i,false);
                if(a==PUNCH||a==SKILL){
                    require(hud.self!=null&&hud.enemy!=null&&!hud.down,"no opponent "+i);
                    checkRange(hud,a,i);
                }
                if(a==SUBSTITUTE)require(step.command.at==hud.substitute,"substitute "+i);
            }
            if(step.action==DuelFlow.Action.STOP)require(i>=203&&flow.completed(),"early stop "+i+" "+step.note);
        }
        System.out.println("221 frames, "+read+" HUDs, decisions "+actions);
        require(flow.completed(),"missing settlement");
        // The old punch at 154 now needs to rebuild the reserve. A real
        // close-range punch and its continuation are checked in practiceReplay.
        for(var a:new DuelCombat.Action[]{SKILL,RETREAT,MOVE,SUBSTITUTE})require(actions.containsKey(a),"missing "+a);
    }
    private static void checkSupport(DuelHud d,DuelCombat.Command c,int i,boolean defending){
        if(c.action!=SUMMON&&c.action!=SCROLL)return;
        require(d!=null&&(defending||d.self!=null&&d.enemy!=null&&!d.down)&&c.validTarget(d),"invalid support "+i);
        require(near(c.at,1178,c.action==SUMMON?149:249,1440,663),"off-center support "+i+" "+c.at);
    }
    private static void cues()throws IOException{
        var tracker=new DuelHud.Tracker();
        for(int i=0;i<14;i++){
            var d=tracker.inspectFrame(pixels(read(String.format("observe152_%03d",i)),1440,663),1440,663);
            require(d!=null&&d.cues.scroll==null,"covered scroll "+i);
        }
        for(String name:new String[]{"duelmatch_028","duelmatch_031","duelmatch_032"}){
            var d=DuelHud.inspect(pixels(read(name),1440,663),1440,663);
            require(d!=null&&d.cues.summon==null&&d.cues.scroll==null,"disabled keys "+name);
        }
        for(String name:new String[]{"duelmatch_034","duelmatch_122","sample153_060","duel_p8"}){
            var d=DuelHud.inspect(pixels(read(name),1440,663),1440,663);
            require(d!=null&&near(d.cues.summon,1178,149,1440,663)&&near(d.cues.scroll,1178,249,1440,663),
                    "lit keys "+name+" "+d);
        }
        var ai=new DuelCombat(true);
        int hp=0;
        for(int i=15;i<=18;i++){
            var d=tracker.inspectFrame(pixels(read("now154_0"+i),1440,663),1440,663,true);
            require(d!=null,"practice hud "+i);
            long t=10000+i*280L;
            var action=ai.decide(t,d,1440);
            if(i==16)hp=d.leftHp;
            if(i==17)require(d.leftHp==hp&&d.cues.damage&&action.action==SUBSTITUTE,"damage before HP changes");
            if(i==18)require(action.action==WAIT||action.action==RETREAT,"escape with occluded marker");
            if(action.at!=null)ai.completed(t+action.duration,action);
        }
    }
    private static void attackReplay(int clip,int start,int end)throws IOException{
        var tracker=new DuelHud.Tracker();
        var ai=new DuelCombat(true);
        for(int i=start-12;i<=end;i++){
            var h=tracker.inspectFrame(pixels(read(String.format("attack%d_%03d",clip,i)),1280,590),1280,590,true);
            long t=10000+167L*i;
            var c=ai.decide(t,h,1280);
            if(clip==3&&i>=109&&i<=115){
                require(h!=null&&h.self!=null&&h.enemy==null&&c.action==APPROACH&&c.keepMoving()
                        &&c.end.x>c.at.x&&c.follow==null,"follow the last ring, no blind attack "+i);
            }
            if(clip==3&&i==116)require(c.action!=APPROACH,"stop after position expires");
            if(clip==2&&(i==161||i==162))
                require(h!=null&&h.cues.effect==DuelHud.Effect.NONE,"dark bench is not a falling object");
            if(clip==1&&(i==117||i==184)||clip==3&&(i==61||i==123)){
                String expected=clip==3?"smoke":i==117?"shadow":"overhead";
                require(c.action==RETREAT&&c.keepMoving()&&ai.trace().contains("warning="+expected),
                        "early "+expected+" at "+clip+"/"+i);
                if(i==61)require(h.enemy==null&&!h.cues.damage,"smoke before the red marker returns");
                if(i==184)require(h.stick==null,"last verified joystick during overhead attack");
            }
            if(c.at!=null)ai.completed(t+c.duration,c);
        }
    }
    private void recent()throws IOException{
        for(int[] dims:SIZES){
            int w=dims[0],h=dims[1];
            var partial=DuelHud.inspect(pixels(read("duel152_now"),w,h),w,h);
            require(partial!=null&&partial.skills.length==2
                    &&near(partial.skills[0],1066,420,w,h)&&near(partial.skills[1],1052,540,w,h),
                    "not enough charges "+w+"x"+h+" "+partial);
        }
        DuelHud.Tracker tracker=new DuelHud.Tracker();
        int seen=0,pairs=0,attacks=0,skills=0;
        DuelCombat ai=new DuelCombat();
        int w=1440,h=663;
        for(int i=0;i<159;i++){
            int[] p=pixels(read(String.format("observe152_%03d",i)),w,h);
            var hud=tracker.inspectFrame(p,w,h);
            long now=10000+i*480L;
            var c=ai.decide(now,hud,w);
            checkSupport(hud,c,i,ai.protecting(now));
            if(hud!=null){
                seen++;
                if(hud.self!=null&&hud.enemy!=null)pairs++;
                if(i==0)require(hud.skills.length==1&&near(hud.skills[0],1052,540,w,h),"inactive skill "+hud);
            }
            if(c.action==SKILL||c.action==PUNCH){
                attacks++;
                require(hud!=null&&hud.self!=null&&hud.enemy!=null&&!hud.down,"blind attack "+i);
                checkRange(hud,c.action,i);
                if(c.action==SKILL){
                    skills++;
                    require(near(c.at,1066,420,w,h)||near(c.at,1052,540,w,h),"off-key "+i+" "+hud+" at="+c.at);
                }
            }
            if(c.at!=null)ai.completed(now+c.duration,c);
        }
        System.out.println("159 recent frames, "+seen+" HUDs, "+pairs+" pairs, "+attacks+" attack decisions");
        require(seen>90&&pairs>30&&attacks>0&&skills>0,"recent fight");
    }
    private static void checkRange(DuelHud hud,DuelCombat.Action a,int i){
        float dx=Math.abs(hud.enemy.x-hud.self.x)/hud.scale,dy=Math.abs(hud.enemy.y-hud.self.y)/hud.scale;
        require(a==PUNCH?dx<=165&&dy<=54:dx<=245&&dy<=60||dx<=340&&dy<=54||dx<=420&&dy<=40,"range "+i);
    }
    private static void practiceReplay()throws IOException{
        int w=1440,h=663,paired=0,falseDown=0;
        DuelHud.Tracker tracker=new DuelHud.Tracker();
        for(int i=0;i<132;i++){
            var d=tracker.inspectFrame(pixels(read(String.format("trainb152_%03d",i)),w,h),w,h);
            if(d==null)continue;
            if(d.self!=null&&d.enemy!=null){
                paired++;
                require(Math.abs(d.self.x-d.enemy.x)<95*d.scale,"overlapping fighters "+i);
            }
            if(d.down)falseDown++;
        }
        require(paired>=50&&falseDown<=2,"occlusion "+paired+" "+falseDown);
        boolean down=false;
        for(int i=28;i<=31;i++){
            var d=DuelHud.inspect(pixels(read("trainc152_0"+i),w,h),w,h);
            if(d!=null&&d.down)down=true;
        }
        require(down,"landing behind blue circle");
        var ai=new DuelCombat(true);
        for(int i:new int[]{59,60,62,64,66}){
            var d=DuelHud.inspect(pixels(read("sample153_0"+i),w,h),w,h);
            long t=10000+i*250;
            var action=ai.decide(t,d,w);
            require(d!=null&&d.combo!=0,"counter "+i);
            if(i==60)require(action.action==SKILL&&action.validTarget(d),"use lit skill "+i+" "+d);
            if(i>60)require(action.action==WAIT,"avoid blind punches during skill effects "+i+" "+d);
            if(action.at!=null)ai.completed(t+action.duration,action);
        }
        require(ai.policy.updates()==1,"count the opener once");
        var right=DuelHud.inspect(pixels(read("duelmatch_096"),w,h),w,h);
        var left=DuelHud.inspect(pixels(read("observe152_006"),w,h),w,h);
        require(Long.bitCount(right.rightFace^left.leftFace)<=8,"portrait alignment");
        System.out.println("132 overlap frames, "+paired+" pairs, "+falseDown+" false downs");
    }
    // Private practice clips sampled at 8 fps. Skip frames before the HUD
    // reader as well as the AI, including time spent finishing a gesture.
    private static void summonReplay(File root,int clip,int phase)throws IOException{
        var tracker=new DuelHud.Tracker();
        var ai=new DuelCombat(true);
        long until=0;
        boolean pursued=false,punched=false;
        String label="clip "+clip+" phase "+phase;
        for(int i=phase;i<=(clip==1?166:122);i+=3){
            long now=20000+i*125L;
            if(now<until)continue;
            var image=ImageIO.read(new File(root,String.format("clip%d/%03d.png",clip,i)));
            var h=tracker.inspectFrame(image.getRGB(0,0,1280,590,null,0,1280),1280,590,true);
            var c=ai.decide(now,h,1280);
            if(clip==1&&i>=151){
                if(i==154){
                    require(h.self==null&&h.cues.partialRing!=null&&h.enemy!=null,
                            label+" expected obscured blue ring");
                    require(c.action==AIR_CHASE&&c.follow==null&&c.duration>0&&c.duration<=125,
                            label+" partial blue ring must only guide a short step");
                }
                if(i==158)require((h.pose==DuelPose.State.VISIBLE||h.pose==DuelPose.State.HIGH)
                        &&c.action==AIR_CHASE&&c.follow!=null&&c.follow.action==PUNCH
                        &&c.duration>=95&&c.duration<=165,label+" missed diagonal catch");
                if(i==157||i==160)require(c.action!=PUNCH&&c.follow==null,
                        label+" blind punch while markers hidden");
                require(c.action!=RETREAT,label+" dodge during summon "+i);
                if(i<=155&&c.action==AIR_CHASE&&c.end.x<c.at.x&&c.end.y>c.at.y)pursued=true;
                if(c.action==PUNCH||c.follow!=null&&c.follow.action==PUNCH)punched=true;
            }
            if(clip==2&&i>=107&&i<=119){
                require((c.action==APPROACH||c.action==AIR_CHASE)&&c.end.x>c.at.x&&c.end.y<c.at.y
                        &&c.follow==null,label+" lost right wall at "+i+" "+c.action);
                pursued=true;
            }
            if(c.at==null)continue;
            until=now+c.duration;
            ai.completed(until,c);
            if(c.follow!=null){
                if(c.action==SUBSTITUTE)until=now+DuelCombat.LANDING_MS;
                until+=c.follow.duration;
                ai.completed(until,c.follow);
            }
        }
        require(pursued,label+" missed first pursuit");
        if(clip==1)require(punched,label+" missed punch");
    }
    public static void main(String[] args)throws IOException{
        if(args.length>0){
            for(int clip=1;clip<=2;clip++)for(int phase=0;phase<3;phase++)
                summonReplay(new File(args[0]),clip,phase);
            System.out.println(count+" summon replay checks passed");
        }
        var test=new CheckDuelVision();
        cues();test.settings();test.recent();test.scrollRegression();buttons();test.replay();practiceReplay();
        attackReplay(1,111,119);attackReplay(1,178,186);attackReplay(2,157,163);
        attackReplay(3,57,64);attackReplay(3,99,126);
        System.out.println(count+" vision and replay checks passed");
    }
}
