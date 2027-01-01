package cn.local.squadpilot;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import static cn.local.squadpilot.RecruitFlow.Action.*;

class CheckRecruit {
    static int failures;
    static void check(BufferedImage source,RecruitFlow.Action expected,String name)throws Exception{
        for(int w:new int[]{1440,1280,1100,960}){
            int h=Math.round(w*1216f/2640);
            BufferedImage b=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
            var g=b.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(source,0,0,w,h,null);
            g.dispose();
            var a=new RecruitFlow(b.getRGB(0,0,w,h,null,0,w),w,h).inspect();
            if(a==FREE_PAIR && (a.tapX(w)<w*.72||a.tapX(w)>w*.77||
                    a.tapY(h)<h*.78||a.tapY(h)>h*.83))throw new AssertionError("off pair");
            if(a==FREE && (a.tapX(w)<w*.61||a.tapX(w)>w*.70||
                    a.tapY(h)<h*.78||a.tapY(h)>h*.83))throw new AssertionError("off button");
            if(a!=expected){failures++;System.out.println(name+" "+w+" "+a);}
        }
    }
    static BufferedImage read(String name)throws Exception{
        return ImageIO.read(new File(".local/recruit/"+name+".png"));
    }
    public static void main(String[] args)throws Exception{
        var pair=read("hundred");
        check(pair,FREE_PAIR,"free 100");
        var cover=pair.createGraphics();
        cover.fillRect(1830,920,104,80);
        cover.dispose();
        check(pair,UNAVAILABLE,"pair without free");
        var shift=new RecruitFlow.State();
        if(shift.stable(FREE)||shift.stable(FREE_PAIR)||!shift.stable(FREE_PAIR))throw new AssertionError();
        shift.sent(FREE_PAIR);
        if(shift.next(FREE)!=UNKNOWN||shift.next(FREE_PAIR)!=UNKNOWN||shift.next(CONFIRM)!=CONFIRM)
            throw new AssertionError();
        check(read("rewards"),CONFIRM,"reward dialog");
        var missing=read("rewards");
        var paint=missing.createGraphics();
        paint.fillRect(850,915,125,70);
        paint.dispose();
        check(missing,UNKNOWN,"missing confirm");
        check(read("paid"),UNAVAILABLE,"paid only");
        check(read("result"),HOME,"returned");
        var flow=new RecruitFlow.State();
        flow.sent(FREE);
        if(flow.next(FREE)!=UNKNOWN||flow.next(CONFIRM)!=CONFIRM)throw new AssertionError();
        flow.sent(CONFIRM);
        if(flow.next(CONFIRM)!=UNKNOWN||flow.next(UNAVAILABLE)!=CLOSE)throw new AssertionError();
        flow.sent(CLOSE);
        if(flow.next(HOME)!=DONE||flow.next(FREE)!=UNKNOWN)throw new AssertionError();
        check(read("home"),HOME,"home");
        check(read("now"),SCROLL,"now");
        check(read("bottom"),TAB,"bottom");
        check(read("fresh"),FREE,"fresh");
        var b=read("normal");
        check(b,FREE,"normal");
        var g=b.createGraphics();
        g.fillRect(1718,920,110,80);
        check(b,FREE,"changed count");
        g.fillRect(1610,920,110,80);
        check(b,UNAVAILABLE,"timer only");
        g.drawImage(read("normal"),0,0,null);
        g.drawImage(read("bottom"),0,1050,410,1216,0,1050,410,1216,null);
        check(b,TAB,"wrong tab with free visible");
        g.dispose();
        var state=new RecruitFlow.State();
        if(state.stable(FREE)||state.stable(UNKNOWN)||state.stable(FREE)||!state.stable(FREE))
            throw new AssertionError("unstable frame");
        if(failures>0)throw new AssertionError(failures);
        System.out.println("56 recruitment checks passed");
    }
}
