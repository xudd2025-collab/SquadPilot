package cn.local.squadpilot;
import java.awt.image.BufferedImage;
import java.awt.RenderingHints;
import java.io.*;
import javax.imageio.ImageIO;
class CheckRealm {
 public static void main(String[] args)throws Exception{
  GlyphFinder finder=new GlyphFinder(new FileInputStream("app/src/main/assets/probes.csv"));
  for(String name:args){
   BufferedImage src=ImageIO.read(new File(name));
   System.out.print(new File(name).getName()+" ");
   for(int[] size:new int[][]{{1440,663},{1440,648},{1280,720},{1440,720},{1440,665},{1440,664},{1440,640},{1440,700}}){
    int w=size[0],h=size[1];
    var im=new BufferedImage(w,h,1);
    var g=im.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    g.drawImage(src,0,0,w,h,null);g.dispose();
    int[] p=im.getRGB(0,0,w,h,null,0,w);
    var f=RealmFlow.inspect(p,w,h,true);
    if(name.contains("083654")){
      assert f.state()==RealmFlow.State.FULL;
      RealmFlow flow=new RealmFlow();
      assert !flow.act(f,1000)&&!flow.act(f,8000);
    }
    if(name.contains("realm5.")||name.contains("realm14.")){
      if(f.state()!=RealmFlow.State.START)throw new AssertionError("missed team "+w+" "+h);
      var flow=new RealmFlow();
      assert !flow.act(f,1000)&&flow.act(f,1600)&&!flow.act(f,1900);
      // Rotate the three status columns to test the captain in either other slot.
      for(int shift:new int[]{1,2}){
        int[] moved=p.clone();
        for(int slot=0;slot<3;slot++){
          int dx=Math.round((((slot+shift)%3)-slot)*455*w/2640f);
          for(int y=h*67/100;y<h*83/100;y++)
            System.arraycopy(p,y*w+Math.round((733+slot*455)*w/2640f),moved,
                y*w+Math.round((733+slot*455)*w/2640f)+dx,Math.round(450*w/2640f));
        }
        assert RealmFlow.inspect(moved,w,h,false).state()==RealmFlow.State.START:shift+" "+w+" "+h;
      }
      for(int y=h*70/100;y<h*83/100;y++)java.util.Arrays.fill(p,y*w+w*62/100,y*w+w*70/100,0);
      assert RealmFlow.inspect(p,w,h,false).state()==RealmFlow.State.FULL;
    }
    if(name.contains("streetVerify.")){
      assert f.state()==RealmFlow.State.WAIT;
      var v=new RealmFlow.View(p,w,h,w/2640f,h/1216f);
      assert v.shifted(RealmSigns.CAP,683)||v.shifted(RealmSigns.CAP,227):"two player captain missing";
    }
    if(name.contains("realm13."))assert f.state()==RealmFlow.State.WAIT;
    if(name.contains("realm12."))assert f.state()==RealmFlow.State.REMATCH;
    if(name.contains("realm7.")||name.contains("realm11."))assert f.state()==RealmFlow.State.BATTLE&&f.vx()>0;
    System.out.print(f.state()+"("+f.vx()+","+f.vy()+") ");
    if(name.contains("083945")||name.contains("0547")||name.contains("realm0.")){
      var r=RealmFlow.village(finder,p,w,h);if(name.contains("083945"))assert RealmFlow.shiftRight(r,w):w+" "+h;
    }
   }
   System.out.println();
  }
 }
}




