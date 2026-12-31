package cn.local.squadpilot;
import java.awt.image.BufferedImage;
import java.awt.RenderingHints;
import java.io.*;
import javax.imageio.ImageIO;
import static cn.local.squadpilot.TrialFlow.Scene.*;

class CheckSizes {
    static BufferedImage resize(BufferedImage src,int w,int h,int dw,int dh){
        BufferedImage image=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        var g=image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src,(w-dw)/2,(h-dh)/2,dw,dh,null);
        g.dispose();
        return image;
    }
    public static void main(String[] args)throws Exception{
        GlyphFinder finder=new GlyphFinder(new FileInputStream("app/src/main/assets/probes.csv"));
        String[] names={"pending","ready","confirm","sweeping","end","reset","zero","vip","cleared"};
        TrialFlow.Scene[] expected={UNKNOWN,MENU,RESET_AVAILABLE,ROSTER,TEAM_CONFIRM,TICKETS,RUNNING,RESET_AVAILABLE,RESET_CONFIRM,FAST,REWARD,CLEARED};
        BufferedImage[] src=new BufferedImage[expected.length];
        for(int i=0;i<names.length;i++)src[i+3]=ImageIO.read(new File(".local/"+names[i]+".png"));
        for(int i=0;i<3;i++)src[i]=ImageIO.read(new File(args[i]));
        int fails=0;
        for(int[] size:new int[][]{{1280,720},{1920,1080},{2160,1080},{2340,1080},{2400,1080},{2640,1216},{3200,1440},{1600,720}}){
            int W=size[0],H=size[1];
            float scale=Math.min(1f,Math.min(1440f/W,720f/H));
            int w=Math.round(W*scale),h=Math.round(H*scale);
            System.out.print(W+"x"+H);
            for(String mode:new String[]{"stretch","fit","center"}){
                int dw=(!mode.equals("stretch")&&(mode.equals("center")== (W*1216<H*2640)))?Math.round(H*2640f/1216):W;
                int dh=(!mode.equals("stretch")&&(mode.equals("fit")== (W*1216<H*2640)))?Math.round(W*1216f/2640):H;
                System.out.print(" "+mode+"=");
                for(int i=0;i<src.length;i++){
                    var image=resize(resize(src[i],W,H,dw,dh),w,h,w,h);
                    int[] p=image.getRGB(0,0,w,h,null,0,w);
                    var match=TrialFlow.locate(p,w,h);var scene=match.scene();
                    boolean ok;
                    if(i==0){
                        var r=TrialFlow.village(finder,p,w,h);
                        ok=r.village()&&r.trial!=null&&!r.trialAmbiguous&&scene==UNKNOWN;
                        if(ok)ok=Math.abs((r.trial.x+r.trial.w/2)/scale-(W-dw)/2-1883*dw/2640f)<29*dw/2640f;
                    }else{
                        ok=scene==expected[i];
                        int x=expected[i].x,y=expected[i].y;
                        ok&=Math.abs(match.x()/scale-(W-dw)/2-x*dw/2640f)<50*dw/2640f;
                        ok&=Math.abs(match.y()/scale-(H-dh)/2-y*dh/1216f)<40*dh/1216f;
                    }
                    if(!ok){fails++;System.out.print(i+"="+scene);}
                    System.out.print(ok?"+":"-");
                }
            }
            System.out.println();
        }
        if(fails>0)throw new AssertionError(fails);
    }
}
