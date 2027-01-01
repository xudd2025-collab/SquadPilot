package cn.local.squadpilot;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import static cn.local.squadpilot.CoinFlow.Scene.*;
import static cn.local.squadpilot.CoinFlow.Step.*;

class CheckCoin {
    public static void main(String[] args)throws Exception{
        int failures=0,total=0;
        var finder=new GlyphFinder(new FileInputStream("app/src/main/assets/probes.csv"));
        for(String name:new String[]{"coinhome","coinfirst","coinsecond","coinpaid","coinreturn","rankbefore","rankdone","normal","obscured"}){
            var src=ImageIO.read(new File(".local/recruit/"+(name.equals("obscured")?"coinfirst":name)+".png"));
            for(int[] size:new int[][]{{2640,1216},{1280,720},{1920,1080},{2400,1080},{2340,1080},{2160,1080},{3200,1440},{960,540},{2560,1600},{2800,1260}}){
                float scale=Math.min(1f,Math.min(1440f/size[0],720f/size[1]));
                int w=Math.round(size[0]*scale),h=Math.round(size[1]*scale);
                for(boolean fit:new boolean[]{true,false}){
                    var b=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
                    var g=b.createGraphics();
                    g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    float k=Math.min(w/2640f,h/1216f);
                    int a=fit?Math.round(k*2640):w,c=fit?Math.round(k*1216):h;
                    int x=(w-a)/2,y=(h-c)/2;
                    g.drawImage(src,x,y,a,c,null);
                    if(name.equals("obscured"))g.fillRect(x+a*558/960,y+c*331/442,a*84/960,c*30/442);
                    g.dispose();
                    int[] p=b.getRGB(0,0,w,h,null,0,w);
                    var coin=CoinFlow.locate(p,w,h);
                    var rank=RankFlow.locate(p,w,h);
                    var expected=switch(name){
                        case "coinhome","coinreturn" -> HOME;
                        case "coinfirst" -> ZERO;
                        case "coinsecond" -> ONE;
                        case "coinpaid" -> PAID;
                        default -> UNKNOWN;
                    };
                    var board=name.equals("rankbefore")?RankFlow.Scene.READY:name.equals("rankdone")?RankFlow.Scene.LIKED:RankFlow.Scene.UNKNOWN;
                    boolean valid=coin.scene()==expected&&rank.scene()==board;
                    if(expected==HOME){
                        var map=TaskView.village(finder,p,w,h,true);
                        valid&=map.village()&&map.rank!=null&&!map.rankAmbiguous
                            &&Math.abs(map.rank.x+map.rank.w/2-(x+a*351/960))<12
                            &&Math.abs(map.rank.y+map.rank.h/2-(y+c*99/442))<12;
                    }
                    var bounds=board==RankFlow.Scene.UNKNOWN?coin.bounds():rank.bounds();
                    if(expected!=UNKNOWN||board!=RankFlow.Scene.UNKNOWN)valid&=Math.abs(bounds.tapX(818,w)-(x+a*818/960))<6&&Math.abs(bounds.tapY(346,h)-(y+c*346/442))<6;
                    total++;
                    if(!valid){failures++;System.out.println(name+" "+w+"x"+h+" "+fit+" "+coin.scene()+" "+rank.scene());}
                }
            }
        }
        var f=new CoinFlow();
        if(f.next(HOME)!=WAIT||f.next(HOME)!=OPEN||f.next(ZERO)!=WAIT||f.next(ZERO)!=FREE
                ||f.next(ZERO)!=WAIT||f.next(ZERO)!=WAIT||f.next(ONE)!=WAIT||f.next(ONE)!=FREE
                ||f.next(ONE)!=WAIT||f.next(ONE)!=WAIT||f.next(PAID)!=WAIT||f.next(PAID)!=CLOSE
                ||f.next(HOME)!=WAIT||f.next(HOME)!=DONE||f.taps!=2)throw new AssertionError();
        var paid=new CoinFlow();
        if(paid.next(PAID)!=WAIT||paid.next(PAID)!=CLOSE||paid.taps!=0)throw new AssertionError();
        var last=new CoinFlow();
        if(last.next(ONE)!=WAIT||last.next(ONE)!=FREE||last.next(ZERO)!=WAIT||last.next(ZERO)!=WAIT
                ||last.next(PAID)!=WAIT||last.next(PAID)!=CLOSE||last.taps!=1)throw new AssertionError();
        if(failures>0)throw new AssertionError(failures);
        System.out.println(total+" viewport checks passed");
    }
}
