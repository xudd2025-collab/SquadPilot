package cn.local.squadpilot;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Between tasks, return to the village only if the counter and X agree. */
public final class CheckLobbyExit {
    public static void main(String[] args) throws Exception {
        int count=0;
        for(String name:new String[]{"raid_zero","sweep_result14","sweep14","wealth_lobby","harvest_042","sweep_run14","wealth_stable14","wealth_zero"}){
            BufferedImage frame=ImageIO.read(new File(".local/checks/"+name+".png"));
            for(int width:new int[]{960,1152,1280,1320,1440}){
                int height=Math.round(width*1216f/2640);
                BufferedImage view=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
                Graphics2D g=view.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(frame,0,0,width,height,null);g.dispose();
                int[] p=view.getRGB(0,0,width,height,null,0,width);
                RaidLobby lobby=RaidLobby.inspect(p,width,height);
                WealthLobby wealth=WealthLobby.inspect(p,width,height);
                int[] close=(lobby.visible&&lobby.remaining==0||wealth.settled)?LobbyExit.locate(p,width,height):null;
                boolean exhausted=name.equals("raid_zero")||name.equals("wealth_stable14");
                if((close!=null)!=exhausted||close!=null&&
                       Math.hypot(close[0]-width*1270/1320f,close[1]-height*27/608f)>height*.018)
                    throw new AssertionError(name+" "+width+" remaining="+lobby.remaining+" exit="+java.util.Arrays.toString(LobbyExit.locate(p,width,height)));
                count++;
            }
        }
        System.out.println(count+" lobby exits passed");
    }
}
