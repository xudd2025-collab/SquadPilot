package cn.local.squadpilot;

import java.util.*;
import java.util.regex.Pattern;

/** An explicit, positive in-battle action. A generic OK button never qualifies. */
final class WealthOffer {
    final String label;
    final int x,y;
    private WealthOffer(String label,int x,int y){this.label=label;this.x=x;this.y=y;}

    static final class Line {
        final String text;
        final int left,top,right,bottom;
        Line(String text,int l,int t,int r,int b){
            this.text=text.replaceAll("[\\s\\p{Z}]","");
            left=l;top=t;right=r;bottom=b;
        }
    }
    private static final Pattern BLOCK=Pattern.compile(
            "一键|完成挑战|购买|扫荡|商店|充值|四倍|勾选|复活|再来|重试|次数不足|不足|(?:取消|放弃|不用|拒绝|禁止|不再|无需|不允许|不要|不可|无法)(?:使用)?(?:金币)?攻击|开启服务|不使用|免费攻击|购买次数|元宝|点券|¥|￥");
    private static final Pattern BUTTON=Pattern.compile(
            "(?:使用|用|消耗|花费)?(?:[1-9][0-9]{0,3})?金币(?:进行|发动)?攻击");
    static WealthOffer inspect(List<Line> lines,int[] pixels,int w,int h){
        WealthOffer found=null;
        StringBuilder context=new StringBuilder();
        for(Line line:lines){
            context.append(line.text).append('\n');
            if(!BUTTON.matcher(line.text).matches())continue;
            if(found!=null)return null;
            int x=(line.left+line.right)/2,y=(line.top+line.bottom)/2;
            int ht=line.bottom-line.top,wd=line.right-line.left;
            if(Math.abs(x-w/2)>.40*h||y<.48*h||y>.78*h||ht<.021*h||ht>.09*h||
                    wd<ht*2||wd>.51*h||line.left<1||line.right>=w-1)return null;
            // Check for a filled gold control around the lettering, not a text description.
            int warm=0,total=0;
            for(int yy=line.top;yy<=line.bottom;yy++){
                for(int xx=line.left;xx<=line.right;xx++){
                    int p=pixels[yy*w+xx],r=p>>16&255,g=p>>8&255,b=p&255;
                    if(r>=200&&g>102&&g<225&&r-b>120&&r-g>18)warm++;
                    total++;
                }
            }
            if(warm*4<total)return null;
            found=new WealthOffer(line.text,x,y);
        }
        if(found==null||BLOCK.matcher(context).find())return null;
        return new WealthOffer(context.toString(),found.x,found.y);
    }
}
