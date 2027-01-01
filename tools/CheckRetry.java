package cn.local.squadpilot;
import java.io.File;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import static cn.local.squadpilot.RealmFlow.State.*;
class CheckRetry {
 public static void main(String[] args)throws Exception{
  RealmFlow flow=new RealmFlow();
  var loading=new RealmFlow();
  loading.entered=true;
  assert !loading.act(RealmFlow.NONE,100)&&!loading.waitExpired(15099);
  var street=new RealmFlow.Frame(STREET,136,204,0,0,1,1);
  assert !loading.act(street,1200)&&loading.act(street,1800);
  assert !loading.waitExpired(16000);
  assert !loading.act(RealmFlow.NONE,17000)&&loading.waitExpired(32000);
  for(var state:new RealmFlow.State[]{SYSTEM_MATCH,REMATCH,FULL,WAIT,READY,START}){
   var team=new RealmFlow();
   var lobby=new RealmFlow.Frame(state,100,100,0,0,1,1);
   team.act(lobby,1000);
   team.act(lobby,1600);
   for(long ms:new long[]{0,15363,31000,90000,299999}){
    assert !team.act(RealmFlow.NONE,3000+ms);
    assert team.loadingTeam()&&!team.waitExpired(3000+ms);
   }
   assert team.waitExpired(303000);
   assert !team.act(new RealmFlow.Frame(BATTLE,0,0,0,0,1,1),303000);
   assert team.playing&&!team.loadingTeam()&&!team.waitExpired(303000);
  }
  var edge=new GlyphFinder.Result();
  edge.trial=new GlyphFinder.Hit(819,122,30,98,93);
  edge.landmarks.add(edge.trial);
  assert !RealmFlow.shiftRight(edge,1440);
  edge.raid=new GlyphFinder.Hit(938,180,28,109,87);
  assert RealmFlow.shiftRight(edge,1440)&&!edge.village();
  edge.ambiguous=true;
  assert !RealmFlow.shiftRight(edge,1440);
  edge.ambiguous=false;
  edge.challenge=new GlyphFinder.Hit(832,336,26,91,88);
  assert !RealmFlow.shiftRight(edge,1440);
  assert RealmFlow.MAP_STEP>0&&RealmFlow.MAP_STEP<=.15f;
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
