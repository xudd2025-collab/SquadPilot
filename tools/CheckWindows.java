package cn.local.squadpilot;
import java.awt.image.BufferedImage;
import java.awt.RenderingHints;
import java.io.*;
import javax.imageio.ImageIO;
class CheckWindows{
 public static void main(String[] args)throws Exception{
  for(String path:args){
   var src=ImageIO.read(new File(path));
   String name=new File(path).getName();
   for(int[] size:new int[][]{{1440,663},{1440,648},{1280,720},{1440,720},{1440,665},{1440,664},{1440,640},{1440,700}}){
    int w=size[0],h=size[1];
    var im=new BufferedImage(w,h,1);
    var g=im.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    g.drawImage(src,0,0,w,h,null);g.dispose();
    var hit=WindowRecovery.detect(im.getRGB(0,0,w,h,null,0,w),w,h,!name.startsWith("duel_"),name.startsWith("raid")||name.startsWith("sweep"),name.matches("(confirm|pending|zero|ready|reset|vip|end).png"),true);
    boolean want=name.matches("(realmSettings|realmRules|ninjaPicker|jewels|streetNow|realm1|realm2).png")||name.contains("083314")||name.contains("080554");
    if(want!=(hit!=null))throw new AssertionError(name+" "+w+" "+h+" "+hit);
    if(name.contains("083314")){
      assert hit.x()>w*.95&&hit.y()<h*.08;
      assert WindowRecovery.detect(im.getRGB(0,0,w,h,null,0,w),w,h,true,false,false,false)==null;
    }
    if(name.contains("080616")||name.contains("080928")||name.equals("raid_zero.png"))
      assert WindowRecovery.page(im.getRGB(0,0,w,h,null,0,w),w,h)!=null:name+" "+w+" "+h;
    if(name.equals("raid_lobby.png")||name.contains("080547"))
      assert WindowRecovery.page(im.getRGB(0,0,w,h,null,0,w),w,h)==null;
    if(hit!=null){
      var guard=new WindowRecovery();
      assert !guard.confirm(hit,1000);
      guard.clear();
      assert !guard.confirm(hit,1600)&&guard.confirm(hit,2300)&&!guard.blocked();
    }
   }
  }
 }
}



