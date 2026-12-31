package cn.local.squadpilot;
import javax.imageio.ImageIO;
import java.io.File;
import java.awt.image.BufferedImage;
class CheckSub {
 public static void main(String[] files)throws Exception{
  var flow=new RealmFlow();
  long now=0;
  for(String file:files){
   var image=ImageIO.read(new File(file));
   int w=1440,h=663;
   var small=new BufferedImage(w,h,1);
   var g=small.createGraphics();
   g.drawImage(image,0,0,w,h,null);g.dispose();
   var f=RealmFlow.inspect(small.getRGB(0,0,w,h,null,0,w),w,h,false);
   boolean sub=flow.substitute(f,now);
   System.out.println(file+" hp="+f.hp()+" buttons="+f.buttons()+" substitute="+sub);
   assert sub==(now>0);
   assert !flow.substitute(f,now+200);
   now+=1400;
  }
 }
}
