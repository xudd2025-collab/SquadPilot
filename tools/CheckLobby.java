package cn.local.squadpilot;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.ImageIO;

/**
 * Run from SquadPilot with a desktop JDK and the private local fixtures.
 * javac -d .local/pc app/src/main/java/cn/local/squadpilot/RaidLobby.java tools/CheckLobby.java
 * java -cp .local/pc cn.local.squadpilot.CheckLobby
 */
public class CheckLobby {
    static int tests, failed;
    static final int[][] SIZES = {
        {1440,663}, {1320,608}, {1280,590}, {960,442}, {1280,720}, {960,720}, {1440,620}
    };

    static BufferedImage load(String name) throws IOException {
        return ImageIO.read(new File(".local/checks/"+name+".png"));
    }
    static RaidLobby inspect(BufferedImage src,int width,int height) {
        BufferedImage dst = new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        float scale=Math.min((float)width/src.getWidth(), (float)height/src.getHeight());
        int dw=Math.round(scale*src.getWidth()), dh=Math.round(scale*src.getHeight());
        g.drawImage(src,(width-dw)/2,(height-dh)/2,dw,dh,null);
        g.dispose();
        return RaidLobby.inspect(dst.getRGB(0,0,width,height,null,0,width),width,height);
    }

    static void check(String name,boolean visible, int count,boolean marked) throws IOException {
        BufferedImage image = load(name);
        boolean sweep=name.equals("sweep14")||name.equals("current14");
        for (int[] size : SIZES) {
            RaidLobby r=inspect(image,size[0],size[1]);
            float s=Math.min(size[0]/2640f,size[1]/1216f);
            float ox=(size[0]-s*2640)/2, oy=(size[1]-s*1216)/2;
            boolean ok=sweep==r.sweep && sweep==r.free && visible==r.visible && r.remaining==count && r.boosted==marked
                    && r.boostSafe==(visible && !marked) && visible==r.cost100
                    && (!visible || (Point.distance(ox+2452*s,oy+1029*s,r.x,r.y)<20*s
                    && Point.distance(ox+1326*s,oy+1145*s,r.checkX,r.checkY)<12*s));
            tests++;
            if(!ok || size[0]==1440 && size[1]==663) {
                System.out.printf("%s %s %dx%d match=%d,%d boost=%s:%d,%d count=%d price=%b%n",
                    ok?"ok":"FAIL",name,size[0],size[1],r.x,r.y,r.boosted?"on":r.boostSafe?"off":"?",
                    r.checkX,r.checkY,r.remaining,r.cost100);
            }
            if(!ok) failed++;
        }
    }

    static void expect(String name, boolean ok) {
        tests++;
        if (!ok) {
            System.err.println("FAIL " + name);
            failed++;
        }
    }

    static void synthetic() throws IOException {
        BufferedImage covered = load("raid_after1_clear");
        Graphics2D g = covered.createGraphics();
        g.setColor(Color.BLACK);
        g.fillRect(1712,1055,80,48); // counter
        g.fillRect(1291,1104,80,84); // checkbox
        g.fillRect(1732,1129,25,36); // first 0 in 100
        g.dispose();
        BufferedImage zero = load("raid_zero");
        BufferedImage noLabel = load("sweep14");
        g=noLabel.createGraphics();
        g.setColor(Color.BLACK);
        g.fillRect(1180,939,210,79);
        g.dispose();
        BufferedImage noButton = load("sweep14");
        g=noButton.createGraphics();
        g.setColor(Color.BLACK);
        g.fillRect(2320,855,310,347);
        g.dispose();
        for(int[] size:SIZES) {
            String tag=size[0]+"x"+size[1];
            RaidLobby r=inspect(covered,size[0],size[1]);
            expect("covered "+tag, r.visible && !r.boosted
                    && !r.boostSafe && r.remaining==-1 && !r.cost100);
            r=inspect(noLabel,size[0],size[1]);
            expect("hidden free label "+tag,r.visible&&r.sweep&&!r.free);
            r=inspect(noButton,size[0],size[1]);
            expect("hidden primary button "+tag,!r.visible);
            r=inspect(zero,size[0],size[1]);
            expect("daily limit 0/2 "+tag+" count="+r.remaining, r.visible && r.remaining==0 &&
                    !r.boosted && !r.boostSafe && !r.cost100);
        }
    }
    public static void main(String[] args) throws IOException {
        check("after",true,2,false);
        check("raid_ready",true,2,false);
        check("raid_after1",true,1,true);
        check("raid_after1_clear",true,1,false);
        check("sweep14",true,1,false);
        check("current14",true,1,false);
        check("raid_f1_000",false,-1,false);
        check("raid_freeCheck",false,-1,false);
        check("raid_home_001",false,-1,false);
        check("wealth_lobby",false,-1,false);
        check("wealth_prize",false,-1,false);
        synthetic();
        System.out.printf("%d/%d passed%n",tests-failed,tests);
        if(failed>0)throw new AssertionError(failed+" regressions");
    }
}
