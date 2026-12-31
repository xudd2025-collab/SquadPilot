package cn.local.squadpilot;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;

/**
 * Desktop regression against the private .local/checks fixtures. Run from SquadPilot.
 * javac -d .local/wealthentry app/src/main/java/cn/local/squadpilot/GlyphFinder.java tools/CheckWealthEntry.java
 * java -cp .local/wealthentry cn.local.squadpilot.CheckWealthEntry
 */
public final class CheckWealthEntry {
    private final GlyphFinder finder;
    private static final int[][] SIZES={
        {1440,663},{1320,608},{1280,590},{960,442},{1280,720},{960,720},{1440,620}
    };
    private int checks,failures;
    private double worst,millis;

    private CheckWealthEntry() throws IOException {
        finder=new GlyphFinder(new FileInputStream("app/src/main/assets/probes.csv"));
    }
    private static BufferedImage load(String name) throws IOException {
        return ImageIO.read(new File(".local/checks/"+name+".png"));
    }
    private static BufferedImage copy(BufferedImage img){
        BufferedImage dst=new BufferedImage(img.getWidth(),img.getHeight(),BufferedImage.TYPE_INT_RGB);
        Graphics2D g=dst.createGraphics();g.drawImage(img,0,0,null);g.dispose();
        return dst;
    }
    private void check(String name, BufferedImage src, int sx, int sy, boolean duplicate, boolean village) {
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
            GlyphFinder.Result result=finder.find(p,w,h);
            millis+=(System.nanoTime()-begin)/1e6;
            GlyphFinder.Hit found=result.wealth;
            boolean ok=(sx>=0)==(found!=null) && result.wealthAmbiguous==duplicate
                    && result.village()==village && !result.ambiguous;
            if(found!=null&&sx>=0&&!duplicate){
                double diff=Math.hypot(found.x+found.w*.5-x-sx*dw/(double)src.getWidth(),
                        found.y+found.h*.5-y-sy*dh/(double)src.getHeight());
                worst=Math.max(worst,diff);ok&=diff<=4;
            }
            if(!ok)failures++;
            checks++;
            if(!ok||w==1440&&h==663)System.out.printf("%s %s %dx%d wealth=%s duplicate=%b markers=%s%n",
                    ok?"PASS":"FAIL",name,w,h,found,result.wealthAmbiguous,result.landmarks);
        }
    }
    private void run() throws IOException{
        BufferedImage night=load("village2"),day=load("wealth0");
        check("night",night,1017,740,false,true);
        check("shifted",load("main1"),1740,740,false,true);
        check("day",day,1260,730,false,true);
        check("day-shifted",load("off13"),1227,730,false,true);
        check("offer",load("raid_f1_002"),-1,-1,false,false);
        check("lobby",load("wealth_lobby"),-1,-1,false,false);
        BufferedImage obscured=copy(night);
        Graphics2D g=obscured.createGraphics();
        g.fillRect(985,660,60,156);g.dispose();
        check("occluded",obscured,-1,-1,false,true);
        BufferedImage label=night.getSubimage(985,644,64,192);
        BufferedImage duplicate=copy(night);
        g=duplicate.createGraphics();g.drawImage(label,1900,680,null);g.dispose();
        check("duplicate",duplicate,1017,740,true,true);
        BufferedImage isolated=new BufferedImage(2640,1216,BufferedImage.TYPE_INT_RGB);
        g=isolated.createGraphics();g.drawImage(label,1288,510,null);g.dispose();
        check("isolated",isolated,1320,606,false,false);
        System.out.printf("%d/%d passed, max center error %.2f px, mean time %.2f ms%n",
                checks-failures,checks,worst,millis/checks);
        if(failures!=0)throw new AssertionError(failures+" regressions");
    }
    public static void main(String[] args)throws IOException{
        new CheckWealthEntry().run();
    }
}
