package cn.local.squadpilot;
import java.nio.file.*;
class CheckChase {
 public static void main(String[] args)throws Exception{
  RealmFlow flow=new RealmFlow();
  int attacks=0,old=0,frames=0;
  for(String line:Files.readAllLines(Path.of(args[0]))){
   String[] offsets=line.split(",");
   int x=Integer.parseInt(offsets[0]),y=Integer.parseInt(offsets[1]);
   boolean visible=x!=0||y!=0;
   float scale=1440f/2640;
   if(visible&&Math.abs(x/scale)<=210&&Math.abs(y/scale)<=58)old++;
   var f=new RealmFlow.Frame(RealmFlow.State.BATTLE,visible?500:0,visible?400:0,x,y,scale,scale);
   var m=flow.move(f,frames++*375L);
   if(m.attacks().length>0){
    assert visible&&m.x()==0&&m.y()==0&&m.key()==RealmFlow.Key.PUNCH&&m.duration()>=1200;
    attacks++;
   }
  }
  System.out.println("samples="+frames+" old="+old+" new="+attacks);
 }
}
