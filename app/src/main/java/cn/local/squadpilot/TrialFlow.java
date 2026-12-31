package cn.local.squadpilot;

import static cn.local.squadpilot.TrialSigns.*;

final class TrialFlow {
    enum Scene {
        UNKNOWN(0,0), MENU(1720,495), MAP(1784,1100), RESET_AVAILABLE(1985,1110),
        RESET_CONFIRM(1317,765), ROSTER(1318,994), TEAM_CONFIRM(1318,761),
        TICKETS(1116,762), FAST(1315,788), RUNNING(0,0), REWARD(1320,909),
        CLEARED(0,0), FINISHED(0,0);
        final int x,y;
        Scene(int x,int y){this.x=x;this.y=y;}
    }
    private boolean entered,running,settled;
    private final java.util.EnumSet<Scene> sent=java.util.EnumSet.noneOf(Scene.class);
    private Scene previous=Scene.UNKNOWN;
    boolean seeking(){return !entered;}
    void entered(){entered=true;}
    Scene next(Scene scene){
        if(scene!=Scene.UNKNOWN)entered=true;
        Scene last=previous;
        previous=scene;
        if(scene==Scene.RUNNING)running=true;
        if(scene==Scene.UNKNOWN||scene!=last||scene==Scene.RUNNING)return Scene.UNKNOWN;
        if(scene==Scene.CLEARED)return Scene.CLEARED;
        if(scene==Scene.REWARD)settled=true;
        else if(settled||running){
            return scene==Scene.MAP||scene==Scene.RESET_AVAILABLE?Scene.FINISHED:Scene.UNKNOWN;
        }
        if(scene==Scene.RESET_AVAILABLE&&(sent.contains(Scene.RESET_CONFIRM)||sent.contains(Scene.MAP)))return Scene.UNKNOWN;
        if(scene==Scene.MAP&&(sent.contains(Scene.FAST)||sent.contains(Scene.TICKETS)))return Scene.UNKNOWN;
        return sent.add(scene)?scene:Scene.UNKNOWN;
    }
    record Match(Scene scene,int x,int y) {}
    static Scene inspect(int[] p,int w,int h){return locate(p,w,h).scene();}
    static Match locate(int[] p,int w,int h){
        float sx=w/2640f,sy=h/1216f;
        Match result=new Match(Scene.UNKNOWN,0,0);
        int best=0;
        for(float k:new float[]{0,sx,sy}){
            float dx=k==0?sx:k,dy=k==0?sy:k;
            int map=score(p,w,h,dx,dy,TITLE)+score(p,w,h,dx,dy,SWEEP)+score(p,w,h,dx,dy,TEXT);
            int menu=score(p,w,h,dx,dy,SURVIVAL)+score(p,w,h,dx,dy,TRAINING);
            Scene scene=map>0?Scene.MAP:Scene.MENU;
            int value=map>0?map:menu;
            if(map>0){
                if(score(p,w,h,dx,dy,COUNT)<0)continue;
                int count=count(p,w,h,dx,dy);
                if(count==1&&score(p,w,h,dx,dy,RESET)>0)scene=Scene.RESET_AVAILABLE;
                else if(count==0){
                    if(score(p,w,h,dx,dy,LAST)>0&&score(p,w,h,dx,dy,CHEST)>0)scene=Scene.CLEARED;
                }else continue;
            }else{
                for(int i=0;i<PAIRS.length;i++){
                    int v=score(p,w,h,dx,dy,PAIRS[i][0])+score(p,w,h,dx,dy,PAIRS[i][1]);
                    if(v>value){value=v;scene=SCENES[i];}
                }
            }
            if(value>best){
                best=value;
                result=new Match(scene,Math.round(w/2f+(scene.x-1320)*dx),Math.round(h/2f+(scene.y-608)*dy));
            }
        }
        return result;
    }
    private static final int[][][] PAIRS={{LIST,PREP},{TEAM,YES},{WARNING,LEFT},{RESTART,YES},
            {QUICK,ACCEPT},{WIN,COST},{STOP,STOP_TEXT}};
    private static final Scene[] SCENES={Scene.ROSTER,Scene.TEAM_CONFIRM,Scene.TICKETS,Scene.RESET_CONFIRM,
            Scene.FAST,Scene.REWARD,Scene.RUNNING};
    // A yellow 1 has a middle stroke. A 0 has two sides and a dark center.
    private static int count(int[] p,int w,int h,float dx,float dy){
        int[] hits=new int[4];
        int[] offsets={132,136,148,140}; for(int i=0;i<4;i++)for(int y=1058;y<=1071;y+=3){
            int c=p[(int)(h/2f+(y-608)*dy)*w+(int)(w/2f+offsets[i]*dx)];
            if((c>>16&255)>165&&(c>>8&255)>126&&(c&255)<115)hits[i]++;
        }
        if(hits[1]>=4&&hits[2]<=1)return 1;
        return hits[0]>=3&&hits[2]>=3&&hits[3]<=1?0:-1;
    }
    // Test full-screen scaling and both centered, aspect-preserving layouts.
    private static int score(int[] p,int w,int h,float dx,float dy,int[] probes){
        int hits=0;
        for(int i=0;i<probes.length;i+=2){
            int x=(int)(w/2f+(probes[i]-1320)*dx),y=(int)(h/2f+(probes[i+1]-608)*dy);
            if(x<0||x>=w||y<0||y>=h)return -200;
            int g=p[y*w+x]>>((probes==LAST||probes==CHEST)?16:8)&255;
            if((i%4==0)?g>130:g<88)hits++;
        }
        return hits>=probes.length*0.41?hits:-200;
    }
    static GlyphFinder.Result village(GlyphFinder finder,int[] pixels,int w,int h){
        GlyphFinder.Result r=finder.find(pixels,w,h);
        if(r.trialAmbiguous||(r.village()&&r.trial!=null))return r;
        int height=Math.round(w*1216f/2640);
        if(Math.abs(height-h)<8)return r;
        int[] normalized=new int[w*height];
        for(int y=0;y<height;y++)
            System.arraycopy(pixels,(int)((y+.5f)*h/height)*w,normalized,y*w,w);
        GlyphFinder.Result alt=finder.find(normalized,w,height);
        GlyphFinder.Hit t=alt.trial;
        if(t==null||!alt.village())return r;
        alt.trial=new GlyphFinder.Hit(t.x,t.y*h/height,t.w,t.h*h/height,t.score);
        return alt;
    }
    private static final int[] TRAINING={
990,250,973,717,841,371,887,571,822,460,851,355,998,397,864,412,
830,421,939,635,988,373,912,504,819,376,943,632,826,291,989,297,
973,439,931,686,995,382,861,743,826,391,931,609,829,297,865,275,
894,263,891,296,817,263,924,693,824,319,914,415,847,364,873,589,
993,241,946,315,818,481,905,297,840,410,913,606,828,305,869,748,
991,325,953,349,823,498,881,484,817,433,855,465,835,295,904,696,
816,389,890,577,981,329,885,378,997,343,958,719,841,248,920,539,
970,438,946,474,990,431,916,513,835,286,898,536,856,262,959,249,
    };
    private static final int[] SURVIVAL={
1649,257,1742,292,1650,444,1744,482,1645,413,1719,702,1644,439,1736,394,
1639,315,1679,591,1646,326,1725,542,1805,351,1779,449,1668,425,1728,240,
1648,453,1713,325,1790,328,1755,267,1657,273,1687,288,1630,444,1798,574,
1656,402,1767,438,1804,378,1755,506,1780,287,1776,448,1801,408,1741,564,
1792,244,1707,405,1640,273,1763,701,1779,318,1745,683,1775,246,1780,723,
1674,375,1753,262,1803,253,1695,476,1634,245,1777,450,1646,256,1694,654,
1643,257,1760,667,1801,459,1793,351,1768,323,1755,509,1809,433,1673,600,
1678,498,1717,511,1642,495,1764,357,1797,276,1762,720,1806,350,1739,240,
    };
    private static final int[] TITLE={
923,153,604,137,468,76,731,177,981,118,822,205,964,154,491,124,
523,107,666,202,784,155,978,180,960,152,576,156,564,57,462,132,
965,75,606,135,540,79,582,168,633,58,994,93,851,149,445,178,
497,102,796,202,650,116,896,138,667,91,675,200,943,76,975,164,
880,78,570,91,880,77,716,195,795,117,523,198,537,144,756,116,
530,120,583,205,827,158,816,199,785,91,963,193,717,88,765,204,
926,131,889,175,528,123,500,204,781,135,959,193,645,59,651,148,
986,147,529,200,909,63,465,173,552,120,582,138,964,138,591,144,
    };
    private static final int[] SWEEP={
1800,1078,1730,1020,1744,1093,1711,1079,1774,1104,1781,1039,1783,1098,1776,1021,
1799,1114,1725,1060,1791,1085,1713,1116,1792,1088,1711,1080,1788,1097,1847,1062,
1787,1096,1737,1115,1781,1103,1711,1024,1776,1100,1722,1025,1790,1092,1816,1081,
1798,1080,1752,1021,1789,1096,1714,1048,1773,1113,1727,1111,1786,1094,1803,1028,
1801,1085,1769,1124,1759,1073,1787,1026,1797,1085,1720,1129,1797,1078,1851,1118,
1773,1110,1843,1060,1783,1094,1838,1061,1789,1100,1720,1052,1802,1113,1847,1074,
1767,1114,1850,1059,1789,1084,1719,1044,1764,1116,1851,1041,1797,1077,1814,1033,
1801,1112,1851,1089,1780,1109,1745,1114,1797,1097,1840,1054,1768,1111,1720,1080,
    };
    private static final int[] TEXT={
1851,1161,1869,1173,1712,1155,1785,1174,1851,1160,1718,1176,1796,1160,1783,1168,
1856,1160,1702,1150,1726,1141,1869,1167,1863,1141,1827,1165,1815,1144,1785,1175,
1821,1148,1783,1175,1773,1160,1786,1168,1765,1161,1868,1172,1721,1156,1715,1172,
1835,1161,1735,1149,1796,1159,1826,1173,1850,1160,1714,1173,1859,1149,1714,1174,
1730,1141,1828,1168,1793,1149,1801,1166,1817,1156,1869,1175,1727,1156,1718,1167,
1815,1156,1740,1173,1862,1159,1867,1176,1795,1144,1761,1138,1724,1157,1786,1142,
1702,1157,1824,1176,1861,1159,1736,1172,1753,1164,1827,1157,1704,1157,1698,1149,
1748,1152,1807,1151,1819,1156,1810,1164,1751,1148,1698,1164,1822,1147,1740,1172,
    };
    void interrupted(){previous=Scene.UNKNOWN;}
}

