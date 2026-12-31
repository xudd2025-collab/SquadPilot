package cn.local.squadpilot;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Offline replay of private game captures. Run from the project directory. */
public final class CheckWealthHud {
    private static final int[][] SIZES={{1320,608},{1440,663},{1280,590},{960,442},{1360,720},{960,720}};
    private int seen,bad;
    private double maxError;
    private long elapsed;
    private static BufferedImage load(String name) throws Exception {
        return ImageIO.read(new File(".local/checks/"+name+".png"));
    }
    private void check(String name,BufferedImage src,int[] size,int expected){
        int w=size[0],h=size[1];
        double s=Math.min(w/(double)src.getWidth(),h/(double)src.getHeight());
        int dw=(int)Math.round(src.getWidth()*s),dh=(int)Math.round(src.getHeight()*s);
        int left=(w-dw)/2,top=(h-dh)/2;
        BufferedImage frame=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=frame.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src,left,top,dw,dh,null);
        g.dispose();
        int[] p=frame.getRGB(0,0,w,h,null,0,w);
        long start=System.nanoTime();
        WealthHud hud=WealthHud.inspect(p,w,h);
        elapsed+=System.nanoTime()-start;
        int got=(hud.active?1:0)+(hud.reward?2:0);
        boolean ok=got==expected;
        if(got==1 && expected==1){
            double dx=hud.x-(left+dw*1172/1320.),dy=hud.y-(top+dh*502/608.);
            double error=Math.hypot(dx,dy);
            maxError=Math.max(maxError,error);
            ok=error<=7 && Math.abs(hud.scale-dh/608.)<=.04;
        }
        if(!ok){
            if(bad<20) System.out.printf("FAIL %s %dx%d expected=%d got=%d x=%d y=%d s=%.2f%n",
                name,w,h,expected,got,hud.x,hud.y,hud.scale);
            bad++;
        }
        seen++;
    }
    private void masked(String name,BufferedImage src,int x,int y,int w,int h,int alpha){
        BufferedImage frame=new BufferedImage(src.getWidth(),src.getHeight(),BufferedImage.TYPE_INT_RGB);
        Graphics2D g=frame.createGraphics();
        g.drawImage(src,0,0,null);
        g.setColor(new Color(0,0,0,alpha));
        g.fillRect(x,y,w,h);
        g.dispose();
        check(name,frame,SIZES[1],0);
    }
    private void run() throws Exception {
        for(int i=0;i<=96;i++){
            String name=String.format("harvest_%03d",i);
            BufferedImage frame=load(name);
            int expected=i>=6 && i<=67 ? 1 : i>=76 ? 2 : 0;
            for(int[] size:SIZES) check(name,frame,size,expected);
            if(expected==1){
                masked("dimmed "+name,frame,0,0,1320,608,102);
                masked("missing objective "+name,frame,492,119,337,51,255);
                masked("no attack "+name,frame,1110,440,128,135,255);
                masked("no skills "+name,frame,1000,365,106,235,255);
            }
            if(expected==2){
                masked("no title "+name,frame,550,180,215,28,255);
                masked("no footer "+name,frame,540,555,280,52,255);
            }
        }
        for(int i=0;i<=52;i++){
            String name=String.format("raid_f1_%03d",i);
            BufferedImage raid=load(name);
            check(name,raid,SIZES[1],0);
            if(i>=12 && i<=22){
                // Exercise the alternative gold-fist controls independently
                // of the game mode. This composite exists only in the test.
                BufferedImage battle=load("harvest_042");
                Graphics2D g=battle.createGraphics();
                g.drawImage(raid.getSubimage(991,298,296,288),991,298,null);
                g.dispose();
                for(int[] size:SIZES) check("gold fist "+name,battle,size,1);
            }
        }
        for(String name:new String[]{"wealth0","wealth_zero","wealth_lobby","raid_lobby","raid_ready","raid_zero","main1","village2"}){
            check(name,load(name),SIZES[1],0);
        }
        check("wealth_prize",load("wealth_prize"),SIZES[1],2);
        System.out.printf("%d/%d checks passed, max attack error %.2f px, mean %.2f ms%n",
            seen-bad,seen,maxError,elapsed/(seen*1e6));
        if(bad!=0) throw new AssertionError("Failed checks: "+bad);
    }
    public static void main(String[] args) throws Exception {
        new CheckWealthHud().run();
    }
}
