package cn.local.squadpilot;
import java.awt.image.BufferedImage;
import java.awt.RenderingHints;
import java.io.*;
import javax.imageio.ImageIO;
import static cn.local.squadpilot.TrialFlow.Scene.*;

class CheckTrial {
    public static void main(String[] args)throws Exception{
        TrialFlow fast=new TrialFlow();
        for(var step:new TrialFlow.Scene[]{MENU,RESET_AVAILABLE,RESET_CONFIRM,FAST,REWARD,CLEARED}){
            assert fast.next(step)==UNKNOWN;
            assert fast.next(step)==step;
        }
        TrialFlow normal=new TrialFlow();
        for(var step:new TrialFlow.Scene[]{MAP,ROSTER,TEAM_CONFIRM,TICKETS}){
            assert normal.next(step)==UNKNOWN;
            assert normal.next(step)==step;
            assert normal.next(step)==UNKNOWN;
        }
        assert normal.next(RUNNING)==UNKNOWN;
        assert normal.next(MAP)==UNKNOWN;
        assert normal.next(MAP)==FINISHED;
        GlyphFinder finder=new GlyphFinder(new FileInputStream("app/src/main/assets/probes.csv"));
        for(int w:new int[]{1440,1280,960}){
            TrialFlow flow=new TrialFlow();
            int h=Math.round(w*1216f/2640);
            for(int i=0;i<3;i++){
                BufferedImage image=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
                var g=image.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(ImageIO.read(new File(args[i])),0,0,w,h,null);
                g.dispose();
                int[] p=image.getRGB(0,0,w,h,null,0,w);
                var scene=TrialFlow.inspect(p,w,h);
                System.out.println(w+" "+scene);
                if(i==0){
                    var r=finder.find(p,w,h);
                    System.out.println(r.trial+" village="+r.village());
                    assert r.village()&&r.trial!=null&&!r.trialAmbiguous&&scene==UNKNOWN;
                    flow.entered();
                }else{
                    assert scene==(i==1?MENU:RESET_AVAILABLE);
                    assert flow.next(scene)==UNKNOWN;
                    assert flow.next(scene)==scene;
                    assert flow.next(scene)==UNKNOWN;
                    if(i==2){
                        for(int y=h*93/100;y<h;y++)java.util.Arrays.fill(p,y*w,(y+1)*w,0);
                        assert TrialFlow.inspect(p,w,h)==UNKNOWN;
                    }
                }
            }
        }
    }
}

