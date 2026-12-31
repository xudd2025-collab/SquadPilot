package cn.local.squadpilot;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;

/** Run from SquadPilot against private screenshots in .local/checks. */
public final class CheckWealthLobby {
    private static final int[][] SIZES={
        {1440,663},{1320,608},{1280,590},{960,442},{1280,720},{960,720},{1440,620}
    };
    private int checks,failures;
    private double worst,millis;
    private static BufferedImage load(String name)throws IOException{
        return ImageIO.read(new File(".local/checks/"+name+".png"));
    }
    private void check(String name,BufferedImage src,int expected) {
        for(int[] size:SIZES){
            int w=size[0],h=size[1];
            double scale=Math.min((double)w/src.getWidth(),(double)h/src.getHeight());
            int dw=(int)Math.round(scale*src.getWidth()),dh=(int)Math.round(scale*src.getHeight());
            int x=(w-dw)/2,y=(h-dh)/2;
            BufferedImage frame=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
            Graphics2D g=frame.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(src,x,y,dw,dh,null);g.dispose();
            int[] p=frame.getRGB(0,0,w,h,null,0,w);
            long begin=System.nanoTime();
            WealthLobby result=WealthLobby.inspect(p,w,h);
            millis+=(System.nanoTime()-begin)/1e6;
            boolean ok=result.remaining==expected;
            if(expected==1){
                double leftError=Math.hypot(result.x-x-1136*scale,result.y-y-1083*scale);
                double rightError=Math.hypot(result.quickX-x-1493*scale,result.quickY-y-1083*scale);
                double error=Math.max(leftError,rightError);
                if(result.remaining==1)worst=Math.max(worst,error);
                ok&=result.visible&&error<5&&result.x<w*.5&&result.quickX>w*.5;
            }else{
                ok&=result.x==-1&&result.y==-1&&result.quickX==-1&&result.quickY==-1;
                if(expected==0)ok&=result.visible;
            }
            if(!ok)failures++;
            checks++;
            if(!ok||w==1440&&h==663)System.out.printf("%s %s %dx%d visible=%b remaining=%d challenge=(%d,%d) quick=(%d,%d)%n",
                    ok?"PASS":"FAIL",name,w,h,result.visible,result.remaining,result.x,result.y,result.quickX,result.quickY);
        }
    }
    private void cover(String name,int x,int y,int w,int h)throws IOException{
        BufferedImage masked=load("wealth_lobby");
        Graphics2D g=masked.createGraphics();
        g.setColor(Color.BLACK);g.fillRect(x,y,w,h);g.dispose();
        check(name,masked,-1);
    }
    private void run()throws IOException{
        check("lobby",load("wealth_lobby"),1);
        check("lobby2",load("wealth_now"),1);
        check("empty",load("wealth_zero"),0);
        for(String name:new String[]{"wealth0","village2","raid_lobby","raid_f1_002",
                "raid_f1_010","harvest_042","wealth_prize"})check(name,load(name),-1);
        cover("missing digit",1378,930,30,55);
        cover("missing left",995,1020,280,119);
        cover("missing right",1355,1020,280,119);
        cover("missing title",920,615,776,231);
        BufferedImage swapped=load("wealth_lobby");
        Graphics2D swap=swapped.createGraphics();
        BufferedImage labels=load("wealth_lobby");
        swap.drawImage(labels.getSubimage(1355,1020,280,119),997,1020,null);
        swap.drawImage(labels.getSubimage(997,1020,280,119),1355,1020,null);
        swap.dispose();check("reversed buttons",swapped,-1);
        for(int digit:new int[]{0,2,8}){
            BufferedImage counter=load("wealth_lobby");
            Graphics2D text=counter.createGraphics();
            text.setColor(Color.BLACK);text.fillRect(1380,937,25,49);
            text.setColor(new Color(252,214,86));text.setFont(new Font(Font.SANS_SERIF,Font.BOLD,34));
            text.drawString(String.valueOf(digit),1382,972);text.dispose();
            check("unexpected digit "+digit,counter,-1);
        }
        BufferedImage dimmed=load("wealth_lobby");
        Graphics2D g=dimmed.createGraphics();
        g.setColor(new Color(0,0,0,140));g.fillRect(0,0,dimmed.getWidth(),dimmed.getHeight());g.dispose();
        check("modal dimming",dimmed,-1);
        System.out.printf("%d/%d passed, max button error %.2f px, mean time %.2f ms%n",
                checks-failures,checks,worst,millis/checks);
        if(failures!=0)throw new AssertionError(failures+" regressions");
    }
    public static void main(String[] args)throws IOException{new CheckWealthLobby().run();}
}
