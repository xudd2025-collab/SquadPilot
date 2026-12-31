package cn.local.squadpilot;

import static cn.local.squadpilot.RaidFlow.Action.*;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.Arrays;

/**
 * Desktop-only replay, from SquadPilot with the private reference frames.
 * javac -encoding UTF-8 -d .local/testflow app/src/main/java/cn/local/squadpilot/{RaidFlow,RaidLobby,RaidSigns,BattleHud}.java tools/CheckRaid{,Flow}.java
 * java -cp .local/testflow cn.local.squadpilot.CheckRaidFlow
 * Every action here is an assertion on a value returned by RaidFlow. No input driver.
 */
public final class CheckRaidFlow {
    private static int checks;
    private record Frame(RaidLobby lobby, BattleHud hud, RaidSigns signs) {
        static Frame inspect(int[] pixels,int w,int h) {
            return new Frame(RaidLobby.inspect(pixels,w,h), BattleHud.inspect(pixels,w,h),
                    RaidSigns.inspect(pixels,w,h));
        }
    }
    private static void expect(boolean ok,String label) {
        if(!ok)throw new AssertionError(label);
        checks++;
    }
    private static final class Run {
        final RaidFlow flow;
        long now;
        int matches, toggles, sweeps;
        Run(boolean coins){flow=new RaidFlow(coins,0);}
        RaidFlow.Step see(Frame f,RaidFlow.Action expected) {
            RaidFlow.Step step=flow.next(now,f.lobby,f.hud,f.signs);
            expect(step.action==expected,"t="+now+" expected "+expected+" got "+step.action+" "+step.note);
            boolean touch=expected!=STOP&&expected!=WAIT&&expected!=SEEK;
            expect(step.touch()==touch,"Incorrect touch flag for "+expected);
            if(!flow.gold)expect(step.action!=ACCEPT,"Free mode accepted a charge");
            if(step.action==MATCH){
                expect(step.x==f.lobby.x&&step.y==f.lobby.y,"Wrong match button");
                matches++;
            }
            if(step.action==SWEEP){
                expect(f.lobby.free&&f.lobby.sweep&&f.lobby.boostSafe&&f.lobby.remaining==1,"Sweep prerequisites");
                expect(step.x==f.lobby.x&&step.y==f.lobby.y,"Sweep must target the primary button");
                sweeps++;
            }
            if(step.action==AUTO)toggles++;
            now+=step.delay;
            return step;
        }
        RaidFlow.Step twice(Frame frame,RaidFlow.Action expected) {
            see(frame,WAIT);
            return see(frame,expected);
        }
    }
    private final int w,h;
    private Frame load(String name)throws Exception {
        return Frame.inspect(CheckRaid.pixels(".local/checks/"+name+".png",w,h),w,h);
    }
    private CheckRaidFlow(int width,int height){w=width;h=height;}

    private void replay()throws Exception {
        Frame ready=load("raid_ready"), offer=load("raid_f1_002"), off=load("raid_f1_016"),
                on=load("raid_f1_025"), win=load("raid_f1_044"), marked=load("raid_after1"),
                clear=load("raid_after1_clear");
        expect(ready.lobby.remaining==2&&ready.lobby.boostSafe,"Initial lobby");
        expect(offer.signs.kind==RaidSigns.OFFER&&offer.signs.price100,"Price prompt");
        expect(off.hud.state==BattleHud.OFF&&on.hud.state==BattleHud.ON,"Auto states");
        expect(win.signs.kind==RaidSigns.VICTORY,"Victory");
        expect(marked.lobby.remaining==1&&marked.lobby.boosted,"Reward reset");
        expect(clear.lobby.remaining==1&&clear.lobby.boostSafe,"One free match left");

        // Simulate the second identical encounter. No need to save any new images.
        Run free=new Run(false);
        free.twice(ready,MATCH);
        free.see(ready,WAIT);
        RaidFlow.Step left=free.twice(offer,CONTINUE);
        expect(left.x<w/2&&left.y>h/2,"Expected the free left button");
        free.see(offer,WAIT);
        RaidFlow.Step auto=free.twice(off,AUTO);
        expect(auto.x<w/5&&auto.y<h/2,"Expected the left-side auto button");
        free.see(off,WAIT);
        free.see(on,WAIT);
        free.see(off,WAIT);
        free.twice(win,CLOSE);
        free.see(win,WAIT);
        free.see(ready,WAIT); // Stale count, do not launch again.
        free.twice(marked,CHECK);
        free.see(marked,WAIT);
        free.twice(clear,MATCH);
        free.twice(offer,CONTINUE);
        free.see(on,WAIT); // Already enabled in this encounter.
        free.see(off,WAIT);
        free.see(off,WAIT);
        free.twice(win,CLOSE);
        expect(free.matches==2&&free.toggles==1,"Duplicate input");
        Frame zero=load("raid_zero");
        expect(zero.lobby.remaining==0,"Missing zero on the final screen");
        free.see(zero,STOP);
        expect(free.flow.completed(),"Two matches finished");
        free.see(ready,STOP); // Completion cannot be undone by a stale lobby.

        Run empty=new Run(false);
        empty.see(zero,STOP);
        expect(empty.flow.completed()&&empty.matches==0,"Daily limit already reached");

        Run last=new Run(false);
        last.twice(clear,MATCH);
        last.twice(offer,CONTINUE);
        last.see(on,WAIT);
        last.twice(win,CLOSE);
        last.see(clear,WAIT);
        expect(!last.flow.completed(),"Wait for the counter before chaining tasks");
        last.see(zero,STOP);
        expect(last.flow.completed()&&last.matches==1&&last.toggles==0,"Finish only the last match");

        Frame sweep=load("sweep14");
        Run alternate=new Run(false);
        alternate.twice(ready,MATCH);
        alternate.twice(offer,CONTINUE);
        alternate.see(on,WAIT);
        alternate.twice(win,CLOSE);
        alternate.twice(sweep,SWEEP);
        alternate.see(sweep,WAIT);
        alternate.see(zero,STOP);
        expect(alternate.flow.completed()&&alternate.matches==1&&alternate.sweeps==1,"One match and one free sweep");

        Run noCharge=new Run(true);
        noCharge.twice(sweep,SWEEP);
        expect(noCharge.twice(offer,CONTINUE).x<w/2,"Never accept a sweep charge");
        noCharge.twice(win,CLOSE);
        noCharge.see(zero,STOP);
        expect(noCharge.flow.completed()&&noCharge.matches==0&&noCharge.sweeps==1,"Free last reward");

        Run preset=new Run(true);
        Frame selected=variant("marked");
        RaidFlow.Step uncheck=preset.twice(selected,CHECK);
        expect(uncheck.note.contains("取消"),"Preselected fourfold must be turned off before a free sweep");
        preset.see(selected,WAIT);
        preset.twice(sweep,SWEEP);
        preset.see(zero,STOP);
        Run noLabel=new Run(false);
        Frame hidden=variant("missingFree");
        noLabel.see(hidden,WAIT);
        noLabel.see(hidden,WAIT);
        noLabel.now+=17000;
        noLabel.see(hidden,STOP);
        expect(!noLabel.flow.completed()&&noLabel.sweeps==0,"Never act on an unverified fee");

        Run timeout=new Run(false);
        timeout.twice(sweep,SWEEP);
        timeout.now+=17000;
        timeout.see(sweep,STOP);
        expect(!timeout.flow.completed()&&timeout.sweeps==1,"Do not retry an unconfirmed sweep");

        // These are virtual decisions. No tap is executed and no currency is used.
        Run gold=new Run(true);
        gold.twice(clear,CHECK);
        gold.see(clear,WAIT);
        gold.twice(marked,MATCH);
        RaidFlow.Step right=gold.twice(offer,ACCEPT);
        expect(right.x>w/2&&right.y>h/2,"Expected the opt-in right button");
        gold.see(offer,WAIT);
        Run invalid=new Run(true);
        invalid.twice(marked,MATCH);
        RaidSigns s=offer.signs;
        invalid.see(new Frame(offer.lobby,offer.hud,new RaidSigns(s.kind,s.x,s.y,s.paidX,false)),STOP);
        Run missingPrice=new Run(true);
        missingPrice.see(variant("price"),WAIT);
        missingPrice.now=17000;
        missingPrice.see(variant("price"),STOP);
        expect(!missingPrice.flow.completed(),"Missing price should not advance tasks");
        Run unknown=new Run(false);
        unknown.see(offer,STOP);
        new Run(false).see(off,STOP);
        Run interrupted=new Run(false);
        interrupted.see(ready,WAIT);
        interrupted.see(clear,STOP);
        expect(!interrupted.flow.completed(),"Unexpected count should not advance tasks");
        System.out.println("Passed replay at "+w+"x"+h);
    }

    // Reuse the lobby detector with local, in-memory variants of the same fixture.
    private Frame variant(String mode)throws Exception {
        int stride=2640;
        int[] p=CheckRaid.pixels(".local/checks/"+(mode.equals("price")?"raid_after1_clear":"sweep14")+".png",stride,1216);
        switch(mode){
            case "price":
                for(int y=1127;y<1168;y++)Arrays.fill(p,y*stride+1700,y*stride+1790,0xff000000);
                break;
            case "missingFree":
                for(int y=945;y<1008;y++)Arrays.fill(p,y*stride+1184,y*stride+1378,0xff000000);
                break;
            case "marked":
                int[] marked=CheckRaid.pixels(".local/checks/raid_after1.png",stride,1216);
                for(int y=1096;y<1190;y++)System.arraycopy(marked,y*stride+1280,p,y*stride+1280,106);
                break;
            default:throw new AssertionError(mode);
        }
        BufferedImage src=new BufferedImage(stride,1216,BufferedImage.TYPE_INT_RGB);
        src.setRGB(0,0,stride,1216,p,0,stride);
        BufferedImage dst=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        int dh=Math.min(h,w*1216/stride),dw=Math.round((float)dh*stride/1216);
        g.drawImage(src,(w-dw)/2,(h-dh)/2,dw,dh,null);
        g.dispose();
        return Frame.inspect(dst.getRGB(0,0,w,h,null,0,w),w,h);
    }
    public static void main(String[] args)throws Exception {
        for(int[] size:new int[][]{{1440,663},{1320,608},{1280,590},{960,442},{1392,720}})
            new CheckRaidFlow(size[0],size[1]).replay();
        System.out.println("Passed "+checks+" assertions, desktop-only replay.");
    }
}
