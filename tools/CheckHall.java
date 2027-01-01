package cn.local.squadpilot;

import static cn.local.squadpilot.HallFlow.*;
import static cn.local.squadpilot.HallFlow.Action.*;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.ImageIO;

class CheckHall {
    static int checks;
    static void check(boolean ok,String what){
        if(!ok)throw new AssertionError(what);
        checks++;
    }
    static Screen list(int rows,int active,boolean vip,boolean free){
        return new Screen(Page.LISTING,rows,active,-1,vip,free,false,0,-1,1);
    }
    static Step read(HallFlow flow,Screen s){
        check(flow.next(s).action()==WAIT,"require fresh second frame "+s);
        return flow.next(s);
    }
    static void skip(HallFlow flow,Screen s,int index){
        Step take=read(flow,s);
        check(take.action()==TAKE_ROW&&take.y()==483+190*index,"wrong row "+take);
        var empty=new Screen(Page.ROSTER,0,0,-1,false,false,false,0,-1,0);
        for(int i=0;i<4;i++)check(flow.next(empty).action()==WAIT,"roster loading");
        check(flow.next(empty).action()==BACK_OUT,"empty roster");
    }
    static void rules(){
        for(boolean vip:new boolean[]{false,true})for(boolean free:new boolean[]{false,true}){
            var flow=new HallFlow();
            var s=list(7,0,vip,free);
            for(int i=0;i<3;i++)skip(flow,s,i);
            check(read(flow,s).action()==(vip&&free?REFRESH:DONE),"refresh gate");
            if(vip&&free){
                check(read(flow,s).action()==WAIT,"no double refresh");
                check(read(flow,list(3,0,true,false)).action()==TAKE_ROW,"new group");
            }
        }
        check(read(new HallFlow(),list(7,3,false,false)).action()==DONE,"normal already full");
        check(read(new HallFlow(),list(7,3,true,false)).action()==TAKE_ROW,"vip can continue");
        var flow=new HallFlow();
        check(flow.next(list(0,3,true,true)).action()==WAIT,"one free frame");
        check(flow.next(list(0,3,true,false)).action()==WAIT,"price changed");
        check(flow.next(list(0,3,true,false)).action()==DONE,"no paid refresh");
        check(read(new HallFlow(),new Screen(Page.COLLECT,0,0,-1,false,false,false,0,-1,0)).action()==WAIT,"unexpected dialog");
        Screen exhausted=new Screen(Page.EXHAUSTED,0,5,-1,true,true,false,0,-1,0);
        check(read(new HallFlow(),exhausted).action()==DONE,"no refresh at 0/9");
        var reward=new Screen(Page.EXHAUSTED,0,5,2,true,true,false,0,-1,0);
        flow=new HallFlow();
        check(read(flow,reward).action()==CLAIM_ONE,"claim after daily limit");
        check(read(flow,new Screen(Page.COLLECT,0,0,-1,false,false,false,0,-1,0)).action()==CONFIRM,"confirm all");
        check(read(flow,new Screen(Page.REWARD,0,0,-1,false,false,false,0,-1,0)).action()==DISMISS,"dismiss reward");
        check(read(flow,exhausted).action()==DONE,"finish after claiming");
        flow=new HallFlow();
        var timer=new Screen(Page.LISTING,0,3,-1,true,false,false,0,-1,1,true);
        for(int i=0;i<18;i++)check(flow.next(timer).action()==WAIT,"wait for free count");
        check(read(flow,list(0,3,true,true)).action()==REFRESH,"quota reappeared");
        check(read(flow,new Screen(Page.LISTING,0,3,-1,true,true,false,0,-1,2)).action()==WAIT,"no repeated refresh while loading");
        check(read(flow,exhausted).action()==DONE,"daily cap after refresh");
        flow=new HallFlow();
        check(read(flow,list(7,0,true,true)).action()==TAKE_ROW,"vip first");
        for(int i=0;i<9;i++){
            check(read(flow,new Screen(Page.ROSTER,0,0,-1,false,false,false,0,0,0)).action()==PICK,"pick");
            check(read(flow,new Screen(Page.ROSTER,0,0,-1,false,false,false,1,-1,0)).action()==SEND,"send");
            int rows=new int[]{6,4,0}[i%3];
            check(read(flow,list(rows,Math.min(i+1,3),true,true)).action()==(i==8?DONE:rows==0?REFRESH:TAKE_ROW),"vip cap");
            if(rows==0&&i<8)check(read(flow,list(7,3,true,true)).action()==TAKE_ROW,"continue after refresh");
        }
    }
    static final java.util.Map<File,BufferedImage> images=new java.util.HashMap<>();
    static boolean fit;
    static int phoneW,phoneH;
    static BufferedImage resize(BufferedImage src,int w,int h,boolean centered){
        BufferedImage image=new BufferedImage(w,h,1);
        var g=image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        double k=Math.min(w/2640.,h/1216.);
        int a=centered?(int)Math.round(2640*k):w,b=centered?(int)Math.round(1216*k):h;
        g.drawImage(src,(w-a)/2,(h-b)/2,a,b,null);
        g.dispose();
        return image;
    }
    static int[] pixels(File file,int w,int h)throws IOException{
        if(!images.containsKey(file))images.put(file,ImageIO.read(file));
        return pixels(images.get(file),w,h);
    }
    static int[] pixels(BufferedImage source,int w,int h){
        var image=resize(resize(source,phoneW,phoneH,fit),w,h,false);
        return image.getRGB(0,0,w,h,null,0,w);
    }
    static void verifyExit(Detection detection,int[] p,int w,int h){
        int[] at=detection.exit(p,w,h);
        check(at!=null&&Math.abs(at[0]-detection.tapX(2540,w))<5
                &&Math.abs(at[1]-detection.tapY(54,h))<5,"missed hall exit");
        int[] hidden=p.clone();
        for(int y=detection.tapY(0,h);y<detection.tapY(115,h);y++)
            java.util.Arrays.fill(hidden,y*w+detection.tapX(2450,w),y*w+w,0);
        check(detection.exit(hidden,w,h)==null,"exit covered");
    }
    // Optional local inputs: village, active privilege, paid refresh and a private sequence directory.
    static void replay(String[] args,int w,int h)throws Exception{
        var finder=new GlyphFinder(new FileInputStream("app/src/main/assets/probes.csv"));
        var r=HallFlow.village(finder,pixels(new File(args[0]),w,h),w,h);
        check(r.village()&&r.hall!=null&&!r.hallAmbiguous,"village "+r.hall+" "+r.landmarks);
        int[] vip=pixels(new File(args[1]),w,h),paid=pixels(new File(args[2]),w,h);
        var v=inspect(vip,w,h);
        check(v.screen().free(),"free button "+v);
        var normal=inspect(paid,w,h).screen();
        check(!normal.free()&&!normal.vip()&&normal.claim()==0&&normal.active()==3,"paid button "+normal);
        int left=v.tapX(2310,w);
        for(int y=v.tapY(1052,h);y<h;y++)System.arraycopy(paid,y*w+left,vip,y*w+left,w-left);
        Screen mixed=inspect(vip,w,h).screen();
        check(mixed.vip()&&!mixed.free()&&!mixed.freeButton(),"paid despite membership");
        vip=pixels(new File(args[1]),w,h);
        for(int y=v.tapY(1010,h);y<v.tapY(1050,h);y++)
            java.util.Arrays.fill(vip,y*w+v.tapX(2565,w),y*w+v.tapX(2599,w),0xff161616);
        check(!inspect(vip,w,h).screen().free(),"no readable free quota");
        if(args.length<4)return;
        var flow=new HallFlow();
        Action[] actions={CLAIM_ONE,CONFIRM,DISMISS,TAKE_ROW,PICK,SEND,TAKE_ROW,RECOMMEND,SEND,TAKE_ROW,PICK,SEND,DONE};
        for(int i=0;i<actions.length;i++){
            int[] p=pixels(new File(args[3],"hall"+(i+1)+".png"),w,h);
            var detection=inspect(p,w,h);
            if(i==4){
                var empty=p.clone();
                for(int y=detection.tapY(168,h);y<detection.tapY(878,h);y++)
                    java.util.Arrays.fill(empty,y*w+detection.tapX(1632,w),y*w+detection.tapX(2320,w),0xff35210d);
                Screen roster=inspect(empty,w,h).screen();
                check(roster.page()==Page.ROSTER&&roster.candidate()<0&&roster.chosen()==0,"empty roster");
            }
            Screen s=detection.screen();
            Step choice=read(flow,s);
            check(choice.action()==actions[i],w+"x"+h+" frame "+(i+1)+" "+s+" "+choice);
            if(choice.action()==DONE)verifyExit(detection,p,w,h);
            if(choice.action()!=DONE){
                double k=Math.min(w/2640.,h/1216.);
                check(Math.abs(detection.tapX(choice.x(),w)-(w*.5+(choice.x()-1320)*(fit?k:w/2640.)))<4
                    &&Math.abs(detection.tapY(choice.y(),h)-(h*.5+(choice.y()-608)*(fit?k:h/1216.)))<4,"tap "+i);
            }
        }
    }
    static Screen vipFrame(File dir,String name,int w,int h)throws IOException{
        int[] p=pixels(new File(dir,name+".png"),w,h);
        var d=inspect(p,w,h);
        check(d.screen().page()!=Page.UNKNOWN,"unidentified "+name);
        if(d.screen().page()==Page.EXHAUSTED)verifyExit(d,p,w,h);
        return d.screen();
    }
    // Use the game's own daily counter digits to simulate 0/6 through 6/6.
    // Only the numerator changes. The free button and membership stay visible.
    static final BufferedImage[] counters=new BufferedImage[7];
    static void quotaReplay(File dir,int w,int h)throws IOException{
        String[] frames={"vipstop","vipteste-31","vipteste-25","vipteste-17","vipteste-7","vipteste-1","viptestc-4"};
        for(int n=0;n<frames.length;n++){
            if(counters[n]==null){
                BufferedImage src=resize(ImageIO.read(new File(dir,frames[n]+".png")),2640,1216,false);
                counters[n]=resize(ImageIO.read(new File(dir,"viptestc-4.png")),2640,1216,false);
                var g=counters[n].createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                if(n==1){
                    // The daily counter's slash is gold. Exclude it for narrow digits.
                    g.setColor(java.awt.Color.BLACK);
                    g.fillRect(2572,1018,20,27);
                    g.drawImage(src,2573,1019,2585,1045,2181,1103,2198,1139,null);
                }else g.drawImage(src,2573,1019,2592,1045,2181,1103,2209,1139,null);
                g.dispose();
            }
            int[] p=pixels(counters[n],w,h);
            Detection d=inspect(p,w,h);
            Screen s=d.screen();
            check(s.vip()&&s.freeButton()&&s.free()==(n>0),"free count "+n+"/6 "+s);
            check(read(new HallFlow(),s).action()==(n>0?REFRESH:WAIT),"quota gate "+n);
            if(n==6){
                for(int y=d.tapY(398,h);y<d.tapY(441,h);y++)
                    java.util.Arrays.fill(p,y*w+d.tapX(2220,w),y*w+d.tapX(2300,w),0);
                check(inspect(p,w,h).screen()==NONE,"partially hidden stamp");
            }
        }
    }
    static void vipReplay(File dir,int w,int h)throws IOException{
        quotaReplay(dir,w,h);
        // Each segment begins at a real restart. The older run backed out of
        // the first three-person team, which the new reader can now send.
        String[][] clips={
            {"b-1","b-3","b-5","b-7","b-9","b-11","b-13","b-15","b-17","c-4","d-7","d-9","d-14"},
            {"d-16","d-18","d-20"},
            {"e-1","e-3","e-5","e-7","e-9","e-11","e-17","e-19","e-21","e-23",
             "e-25","e-27","e-29","e-31","e-33","e-35"}
        };
        Action[][] expected={
            {TAKE_ROW,RECOMMEND,SEND,TAKE_ROW,PICK,SEND,TAKE_ROW,PICK,SEND,REFRESH,TAKE_ROW,RECOMMEND,SEND},
            {TAKE_ROW,RECOMMEND,SEND},
            {TAKE_ROW,RECOMMEND,SEND,TAKE_ROW,RECOMMEND,SEND,REFRESH,TAKE_ROW,RECOMMEND,SEND,
             TAKE_ROW,RECOMMEND,SEND,TAKE_ROW,RECOMMEND,SEND}
        };
        var end=vipFrame(dir,"vipstop",w,h);
        check(end.page()==Page.EXHAUSTED&&!end.freeButton(),"completed list "+end);
        check(read(new HallFlow(),end).action()==DONE,"restart at daily cap");
        for(int c=0;c<clips.length;c++){
            var flow=new HallFlow();
            for(int i=0;i<clips[c].length;i++){
                String name=clips[c][i];
                var s=vipFrame(dir,"viptest"+name,w,h);
                if(c==1&&i==0)skip(flow,s,0);
                if(s.listing())check(s.vip(),"lost privilege "+name);
                if(name.equals("e-1"))check(s.active()==4,"fourth scroll");
                if(name.equals("e-17"))check(s.active()==5,"scrolling list");
                if(name.equals("d-14")||name.equals("e-5"))check(s.chosen()==3,"cross-page selection "+s);
                var step=read(flow,s);
                check(step.action()==expected[c][i],name+" "+s+" expected "+expected[c][i]+" got "+step);
            }
            if(c==1)check(read(flow,vipFrame(dir,"vipteste-1",w,h)).action()==TAKE_ROW,"continue after fourth");
            if(c==2)check(read(flow,end).action()==DONE,"finish after last send");
        }
    }
    public static void main(String[] args)throws Exception{
        rules();
        int failures=0;
        if(args.length>=3)for(int[] size:new int[][]{{2640,1216},{1280,720},{1920,1080},{2160,1080},{2340,1080},{2400,1080},{3200,1440},{1600,720},{2560,1600},{960,540}})
            for(boolean centered:new boolean[]{false,true}){
                phoneW=size[0];phoneH=size[1];fit=centered;
                float scale=Math.min(1f,Math.min(1440f/phoneW,720f/phoneH));
                System.out.print(phoneW+"x"+phoneH+" fit="+fit+" ");
                int w=Math.round(phoneW*scale),h=Math.round(phoneH*scale);
                try{
                    replay(args,w,h);
                    if(args.length>=5)vipReplay(new File(args[4]),w,h);
                    System.out.println("ok");
                }
                catch(AssertionError e){System.out.println(e.getMessage());failures++;}
            }
        check(failures==0,failures+" layout failures");
        System.out.println(checks+" hall checks passed");
    }
}
