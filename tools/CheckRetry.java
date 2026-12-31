package cn.local.squadpilot;
import java.io.File;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import static cn.local.squadpilot.RealmFlow.State.*;
class CheckRetry {
 public static void main(String[] args)throws Exception{
  RealmFlow flow=new RealmFlow();
  var black=new RealmFlow.Frame(BATTLE,150,280,20,0,1,1,0,-1);
  var white=new RealmFlow.Frame(BATTLE,150,280,20,0,1,1,0,1);
  assert flow.move(black,0).x()<0;
  assert flow.move(black,2000).attacks().length>0;
  assert flow.move(white,2100).x()>0;
  assert flow.move(white,2300).attacks().length==0;
  flow.act(white,2400);
  var fail=new RealmFlow.Frame(FAILED,1320,470,0,0,1,1);
  assert !flow.act(fail,2500)&&flow.act(fail,2900);
  var room=new RealmFlow.Frame(REMATCH,1522,1110,0,0,1,1);
  assert !flow.act(room,4200)&&flow.act(room,4800);
  assert flow.retryTarget(room).x()==2480&&flow.retryTarget(room).y()==1050;
  flow.act(black,6000);
  assert flow.move(black,6000).x()<0;
  for(String file:args){
   var src=ImageIO.read(new File(file));
   for(int w:new int[]{1440,1280,2640}){
    int h=Math.round(w*1216f/2640);
    var im=new BufferedImage(w,h,1);
    var g=im.createGraphics();
    g.drawImage(src,0,0,w,h,null);g.dispose();
    int[] p=im.getRGB(0,0,w,h,null,0,w);
    var f=RealmFlow.inspect(p,w,h,false);
    int hint=new RealmFlow.View(p,w,h,w/2640f,h/1216f).prompt();
    System.out.println(file+" "+w+" "+f.state()+" "+hint);
    if(file.contains("failure")){
     assert f.state()==FAILED&&hint==-1;
     for(int y=h/5;y<h*27/100;y++)for(int x=w*55/100;x<w*61/100;x++){
      int c=p[y*w+x],r=c>>16&255,v=c>>8&255;
      if(v-r>48)p[y*w+x]=0xffffd700;
     }
     assert new RealmFlow.View(p,w,h,w/2640f,h/1216f).prompt()==1;
    }
    if(file.contains("solo1."))assert f.state()==REMATCH;
   }
  }
 }
}
