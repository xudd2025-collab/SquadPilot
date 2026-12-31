package cn.local.squadpilot;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;
import static cn.local.squadpilot.WealthFlow.Action.*;

/** Desktop replay using the private PNGs in .local/checks. No device or OCR model required. */
public final class CheckWealthFlow {
    private static final int W=1440,H=663;
    private record Frame(WealthLobby lobby,WealthHud hud){}
    private static Frame read(String name)throws IOException {
        BufferedImage src=ImageIO.read(new File(".local/checks/"+name+".png"));
        BufferedImage dst=new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src,0,0,W,H,null);g.dispose();
        int[] p=dst.getRGB(0,0,W,H,null,0,W);
        return new Frame(WealthLobby.inspect(p,W,H),WealthHud.inspect(p,W,H));
    }
    private final Frame lobby,empty,unknown,fight,reward;
    private int checks;
    private CheckWealthFlow()throws IOException{
        lobby=read("wealth_lobby");empty=read("wealth_zero");unknown=read("harvest_000");
        fight=read("harvest_042");reward=read("wealth_prize");
    }
    private void require(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private WealthFlow.Step expect(WealthFlow f,long t,Frame frame,WealthOffer offer,WealthFlow.Action action){
        WealthFlow.Step step=f.next(t,frame.lobby,frame.hud,offer,W,H);
        require(step.action==action,"t="+t+" expected "+action+" got "+step.action+" "+step.note);
        if(action==WAIT||action==STOP)require(step.x==0&&step.y==0,"inactive step has coordinates");
        return step;
    }
    private WealthFlow start(boolean gold){
        WealthFlow f=new WealthFlow(gold);
        require(f.seeking()&&!f.completed(),"initial state");
        expect(f,0,lobby,null,WAIT);
        WealthFlow.Step challenge=expect(f,350,lobby,null,CHALLENGE);
        require(challenge.x==lobby.lobby.x&&challenge.y==lobby.lobby.y&&challenge.x<W/2
                &&lobby.lobby.quickX>W/2,"wrong challenge button");
        return f;
    }
    private WealthFlow combat(boolean gold){
        WealthFlow f=start(gold);
        expect(f,800,fight,null,WAIT);
        expect(f,1200,fight,null,BURST);
        return f;
    }
    private void replay()throws IOException{
        WealthFlow f=start(false);
        int bursts=0,closes=0;
        int[][] targets={{1177,367},{1172,502},{1066,421},{1172,502},{1052,540},{1172,502}};
        // Last 19 frames are the same unclosed reward. Replay them inside the
        // close grace period, then supply the actual post-dismissal screenshot.
        for(int i=0;i<97;i++){
            Frame frame=read(String.format("harvest_%03d",i));
            long t=1000L+Math.min(77,i)*1000L+Math.max(0,i-77)*300L;
            WealthFlow.Action expected=i>=7&&i<=67?BURST:i==77?CLOSE:WAIT;
            WealthFlow.Step step=expect(f,t,frame,null,expected);
            if(step.action==BURST){
                bursts++;
                for(int j=0;j<targets.length;j++){
                    int[] pt=WealthFlow.point(frame.hud,j);
                    require(Math.hypot(pt[0]-targets[j][0]*W/1320.,pt[1]-targets[j][1]*H/608.)<14,
                            "bad skill "+j+" at frame "+i);
                }
            }
            if(step.action==CLOSE){
                closes++;
                require(frame.hud.reward&&step.x==W/2&&step.y>H*.9,"unsafe close");
            }
        }
        expect(f,84100,empty,null,STOP);
        require(f.completed()&&bursts==61&&closes==1,"replay did not finish");
        expect(f,85500,lobby,null,STOP);
        System.out.println("97 frames: 1 challenge, "+bursts+" bursts, "+closes+" close, 0 payments");
    }
    private void interruptions(){
        WealthFlow done=new WealthFlow(true);
        expect(done,0,empty,null,STOP);
        require(done.completed(),"empty was not terminal");
        expect(done,500,lobby,null,STOP);
        WealthFlow lag=start(false);
        for(int i=1;i<33;i++)expect(lag,i*1000L,lobby,null,WAIT);
        expect(lag,35000,lobby,null,STOP);
        require(!lag.completed(),"load timeout must not count as success");
        WealthFlow f=combat(true);
        expect(f,1700,unknown,null,WAIT);
        expect(f,2200,lobby,null,WAIT);
        expect(f,2900,fight,null,WAIT);
        expect(f,3300,fight,null,BURST);
        expect(f,3900,reward,null,WAIT);
        expect(f,4400,unknown,null,WAIT);
        expect(f,4900,reward,null,WAIT);
        expect(f,5400,reward,null,CLOSE);
        expect(f,12500,reward,null,STOP);
        require(!f.completed(),"reward still open must not count as closed");
        expect(combat(false),24000,unknown,null,STOP);
    }
    // Synthetic detector input only: an orange control and OCR line boxes.
    private WealthOffer offer(String button,String... contexts){
        List<WealthOffer.Line> lines=new ArrayList<>();
        for(String context:contexts)lines.add(new WealthOffer.Line(context,570,220,875,250));
        lines.add(new WealthOffer.Line(button,720,394,870,422));
        int[] pixels=new int[W*H];
        for(int y=390;y<=426;y++)Arrays.fill(pixels,y*W+710,y*W+880,0xffffb020);
        return WealthOffer.inspect(lines,pixels,W,H);
    }
    private void offers(){
        WealthOffer.Line control=new WealthOffer.Line("金币攻击",720,394,870,422);
        int[] pixels=new int[W*H];
        require(WealthOffer.inspect(List.of(control),pixels,W,H)==null,"no gold control");
        Arrays.fill(pixels,0xffffb020);
        require(WealthOffer.inspect(List.of(control,control),pixels,W,H)==null,"duplicate controls");
        WealthOffer.Line caption=new WealthOffer.Line("金币攻击",720,193,870,221);
        require(WealthOffer.inspect(List.of(caption),pixels,W,H)==null,"caption at top");
        for(String bad:new String[]{"确认","确定","使用","一键完成","购买金币攻击","不使用金币攻击",
                "不用金币攻击","放弃金币攻击","取消金币攻击","是否使用金币攻击","使用金币攻击吗？"})
            require(offer(bad)==null,"accepted wrong button "+bad);
        for(String bad:new String[]{"充值","金币不足","一键完成","四倍奖励","复活","免费攻击","扫荡",
                "取消金币攻击","放弃金币攻击","不用金币攻击"})
            require(offer("金币攻击",bad)==null,"accepted disallowed context "+bad);
        require(offer("金币攻击","取消")!=null,"separate cancel button");
        WealthOffer a=offer("使用 金币攻击","消耗10金币"),b=offer("使用金币攻击","消耗20金币");
        require(a!=null&&b!=null&&!a.label.equals(b.label),"offer contexts lost");
        require(offer("用金币攻击")!=null&&offer("消耗10金币进行攻击")!=null,"positive controls");
        WealthFlow disabled=combat(false);
        expect(disabled,1700,unknown,a,WAIT);
        expect(disabled,2200,unknown,a,WAIT);
        WealthFlow f=start(true);
        expect(f,800,unknown,a,WAIT);
        expect(f,1300,unknown,a,WAIT);
        expect(f,1800,fight,null,WAIT);
        expect(f,2200,fight,null,BURST);
        expect(f,2700,unknown,a,WAIT);
        expect(f,3200,unknown,b,WAIT);
        expect(f,3700,unknown,null,WAIT);
        expect(f,4200,unknown,a,WAIT);
        WealthFlow.Step coin=expect(f,4700,unknown,a,COIN);
        require(coin.x==795&&coin.y==408&&!f.checkOffer(4800),"coin tap target or limit");
        expect(f,5200,fight,null,WAIT);
        expect(f,5750,fight,null,BURST);
        expect(f,6300,unknown,a,WAIT);
        expect(f,6850,unknown,a,WAIT);
        WealthFlow late=combat(true);
        expect(late,10000,unknown,a,WAIT);
        expect(late,10600,unknown,a,WAIT);
    }
    public static void main(String[] args)throws IOException{
        CheckWealthFlow test=new CheckWealthFlow();
        test.replay();test.interruptions();test.offers();
        System.out.println("PASS "+test.checks+" assertions");
    }
}
