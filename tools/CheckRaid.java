package cn.local.squadpilot;

import java.io.File;
import java.awt.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

/** Replay only local images. There are no touch or device APIs in the replay runner. */
public final class CheckRaid {
    static int[] pixels(String path,int w,int h)throws Exception{
        BufferedImage src=ImageIO.read(new File(path));
        BufferedImage dst=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        int dh=Math.min(h,w*src.getHeight()/src.getWidth()),dw=Math.round((float)dh*src.getWidth()/src.getHeight());
        g.drawImage(src,(w-dw)/2,(h-dh)/2,dw,dh,null);g.dispose();
        return dst.getRGB(0,0,w,h,null,0,w);
    }
    public static void main(String[] args) throws Exception {
        for(String n:args){
            for(int[] size:new int[][]{{1320,608},{1440,663},{1280,590},{960,442},{1392,720}}){
                int w=size[0],h=size[1];
                int[] p=pixels(".local/checks/"+n+".png",w,h);
                RaidSigns s=RaidSigns.inspect(p,w,h);
                RaidLobby l=RaidLobby.inspect(p,w,h);
                System.out.printf("%s %dx%d sign:%d %d,%d 100:%b lobby:%b remain:%d cost:%b checked:%b blank:%b sweep:%b free:%b%n",n,w,h,s.kind,s.x,s.y,s.price100,l.visible,l.remaining,l.cost100,l.boosted,l.boostSafe,l.sweep,l.free);
            }
        }
    }
}
