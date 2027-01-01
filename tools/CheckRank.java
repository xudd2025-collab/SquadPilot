package cn.local.squadpilot;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import static cn.local.squadpilot.RankFlow.Scene.*;
import static cn.local.squadpilot.RankFlow.Step.*;

class CheckRank {
    static int failures;
    public static void main(String[] args)throws Exception{
        var finder=new GlyphFinder(new FileInputStream("app/src/main/assets/probes.csv"));
        for(String name:new String[]{"rankhome","rankreturn","rankbefore","rankliked","rankdone","missing","grey","normal"}){
            String file=name.equals("missing")||name.equals("grey")?"rankdone":name;
            var src=ImageIO.read(new File(".local/recruit/"+file+".png"));
            for(int w:new int[]{1440,1280,1100,960}){
                int h=Math.round(w*1216f/2640);
                var b=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
                var g=b.createGraphics();
                g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(src,0,0,w,h,null);
                if(name.equals("missing"))g.fillRect(w*391/960,h*94/442,w*42/960,h*45/442);
                if(name.equals("grey"))g.copyArea(w*790/960,h*154/442,w*57/960,h*44/442,0,-Math.round(h*59f/442));
                g.dispose();
                int[] p=b.getRGB(0,0,w,h,null,0,w);
                var scene=RankFlow.inspect(p,w,h);
                var expected=switch(name){
                    case "rankbefore" -> READY;
                    case "rankliked","rankdone" -> LIKED;
                    case "grey" -> DISABLED;
                    default -> UNKNOWN;
                };
                if(scene!=expected){failures++;System.out.println(name+" "+w+" "+scene);}
                if(name.equals("rankhome")||name.equals("rankreturn")){
                    var map=finder.find(p,w,h);
                    if(!map.village()||map.rank==null||map.rankAmbiguous||Math.abs(map.rank.x+map.rank.w/2-w*.363)>w*.015){
                        failures++;System.out.println(name+" "+w+" "+map.rank+" "+map.landmarks);
                    }
                }
            }
        }
        var flow=new RankFlow();
        if(flow.next(READY,false)!=WAIT||flow.next(READY,false)!=LIKE||flow.next(READY,false)!=WAIT
                ||flow.next(LIKED,false)!=WAIT||flow.next(LIKED,false)!=CLOSE||flow.next(LIKED,false)!=WAIT
                ||flow.next(UNKNOWN,true)!=DONE)throw new AssertionError();
        if(failures>0)throw new AssertionError(failures);
        System.out.println("Rank checks passed");
    }
}
