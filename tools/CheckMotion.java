package cn.local.squadpilot;
import java.io.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
class CheckMotion{
 public static void main(String[] args)throws Exception{
  var flow=new RealmFlow();
  for(String file:args){
   var src=ImageIO.read(new File(file));
   System.out.print(new File(file).getName()+" ");
   for(int[] size:new int[][]{{1440,663},{1440,648},{1280,720},{1440,720},{1440,665},{1440,664},{1440,640},{1440,700}}){
    int w=size[0],h=size[1];
    var im=new BufferedImage(w,h,1);
    var g=im.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    g.drawImage(src,0,0,w,h,null);g.dispose();
    var f=RealmFlow.inspect(im.getRGB(0,0,w,h,null,0,w),w,h,false);
    if(f.state()!=RealmFlow.State.BATTLE){System.out.print("- ");continue;}
    if(file.contains("liveNear.")||file.contains("liveEdge.")){
      var combo=new RealmFlow();
      var skill=combo.move(f,1000);
      assert skill.key()==RealmFlow.Key.SECOND&&skill.duration()==7000;
      var punch=combo.move(f,8100);
      assert punch.key()==RealmFlow.Key.PUNCH&&punch.duration()==1450;
      assert (f.buttons()&RealmFlow.PAIN)!=0;
    }
    var m=flow.move(f,1000);
    var keys=m.attacks();
    if(file.contains("lostWind2.")||file.contains("lostWind4.")){
      var ult=new RealmFlow();
      assert ult.move(f,1000).key()==RealmFlow.Key.ULTIMATE;
      assert ult.move(f,1400).key()!=RealmFlow.Key.ULTIMATE;
      assert ult.move(f,2300).key()==RealmFlow.Key.ULTIMATE;
    }
    if(file.contains("Wind5"))assert m.mode()==RealmFlow.Mode.CHASE&&m.y()>0;
    if(file.contains("wind1."))assert m.mode()==RealmFlow.Mode.CHASE&&m.x()>0;
    if(file.contains("lostWind2.")||file.contains("lostWind4."))assert m.mode()!=RealmFlow.Mode.SEARCH;
    if(file.contains("lostSeal")||file.contains("seal1.")){
      assert m.mode()==RealmFlow.Mode.SEAL&&keys.length==0;
      if(file.contains("lostSeal"))assert f.sight().enemyX()>0&&m.x()>0;
    }
    if(m.mode()!=RealmFlow.Mode.CLOSE)assert keys.length==0;
    else assert keys.length==1&&m.duration()>=100;
    if(file.contains("noattack3.")||file.contains("noattack4."))assert f.arrow()==-1&&m.x()<0;
    if(file.contains("noattack6."))assert f.arrow()==1&&m.x()>0;
    if(file.contains("solo5.")||file.contains("noattack2.")||file.contains("liveNear.")||file.contains("liveEdge."))assert m.mode()==RealmFlow.Mode.CLOSE;
    if(file.contains("realm7.")||file.contains("realm9.")||file.contains("realm11."))assert m.mode()==RealmFlow.Mode.CHASE&&m.x()>0;
    if(file.contains("solo3.")||file.contains("realm8."))assert m.mode()==RealmFlow.Mode.SEARCH;
    if(m.mode()==RealmFlow.Mode.SEARCH||m.mode()==RealmFlow.Mode.CHASE)assert Math.hypot(m.x(),m.y())>=.43&&Math.hypot(m.x(),m.y())<=1.001;
    System.out.print(m.mode()+"/"+f.arrow()+"@"+Math.round(f.x()/f.sx())+","+Math.round(f.y()/f.sy())+"("+Math.round(f.vx()/f.sx())+","+Math.round(f.vy()/f.sy())+") ");
   }
   System.out.println();
  }
 }
}




