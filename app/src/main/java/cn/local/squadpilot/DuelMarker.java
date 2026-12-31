package cn.local.squadpilot;

/** Small offline logistic classifiers for the two ground markers. See tools/TrainDuel.java. */
final class DuelMarker {
    // Bias, arc coverage, contrast with outer/inner bands, bilateral support,
    // center illumination, diffuse color, visual clutter, bright core.
    private static final float[] BLUE={-8.062852f,4.954023f,9.462431f,9.370361f,8.239303f,1.3823186f,-3.2688725f,3.5216372f,-6.103171f};
    private static final float[] RED_CORE={-7.498946f,4.519004f,3.9480882f,5.3944573f,3.6593807f,8.9217825f,-2.9608164f,.66620654f,3.53514f};
    // Red adds relative warmth, the lower arc and opposing pairs of rim pixels.
    private static final float[] RED={-8.452858f,4.26393f,5.6524124f,5.808953f,2.702756f,3.542986f,-1.3309443f,-.82505256f,2.7541435f,-.9558696f,3.7859151f,3.0586882f};
    interface Sample {void consider(int x,int y,float[] features);}
    // A summon can hide the center and most of the upper rim. Keep a
    // candidate only when both flanks are clean, then check its bottom
    // curve separately. This hint never enters the paired attack samples.
    static final class BlueArc implements Sample {
        private DuelHud.Point center;
        private float best;
        @Override public void consider(int x,int y,float[] f){
            if(f[1]<9/32f||f[4]<2/16f||f[2]!=f[1]||f[3]!=f[1]||f[6]!=0||f[7]!=0)return;
            float score=f[1]+f[4];
            if(score>best){best=score;center=new DuelHud.Point(x,y);}
        }
        DuelHud.Point verify(byte[] mask,int w,int h,float s){
            return trackBlue(mask,w,h,s,center);
        }
    }
    private static int[] ellipse(int w,float dx,float dy){
        int[] offsets=new int[32];
        for(int i=0;i<32;i++){
            double t=Math.PI*i/16;
            offsets[i]=(int)Math.round(Math.cos(t)*dx)+w*(int)Math.round(Math.sin(t)*dy);
        }
        return offsets;
    }
    private static byte color(int c){
        int r=c>>16&255,g=c>>8&255,b=c&255;
        if(g>=165&&b>190&&g-r>45&&b-r>63&&b-g<68)return 1;
        if(r>=137&&r-g>=71&&r-b>=77&&g<153&&Math.abs(g-b)<58)return 2;
        return 0;
    }
    static byte[] mask(int[] p,int w,int h){
        byte[] mask=new byte[w*h];
        fillMask(p,w,h,mask);
        return mask;
    }
    static void fillMask(int[] p,int w,int h,byte[] mask){
        int start=w*(h*2/5);
        java.util.Arrays.fill(mask,0,start,(byte)0);
        for(int i=start;i<w*h;i++)mask[i]=color(p[i]);
    }
    // When the circles overlap the front fighter hides the other circle's
    // core. Look only around the independently detected ring. Require an
    // exposed arc in THIS frame with clear bands on both sides of the rim.
    static DuelHud.Point overlap(boolean own,byte[] mask,int w,int h,float fit,DuelHud.Point other){
        if(other==null)return null;
        int step=Math.max(2,Math.round(3*fit)),target=own?1:2;
        int best=0;
        DuelHud.Point found=null;
        for(float s=fit*.83f;s<=fit*1.16f;s*=1.09f){
            float dx=s*(own?59:72),dy=s*(own?20:24);
            int[] ring=ellipse(w,dx,dy),outer=ellipse(w,dx*1.32f,dy*1.32f);
            int[] inner=ellipse(w,dx*.62f,dy*.62f);
            int mx=(int)Math.ceil(dx*1.32),my=(int)Math.ceil(dy*1.32);
            int span=Math.round(93*fit);
            for(int y=Math.max(h/2+my,other.y-Math.round(43*fit));
                y<=Math.min(h-1-my,other.y+Math.round((own?7:25)*fit));y+=step){
                for(int x=Math.max(mx,other.x-span);x<=Math.min(w-1-mx,other.x+span);x+=step){
                    int at=y*w+x,hits=0,left=0,right=0,noise=0,front=0;
                    for(int i=0;i<32;i++){
                        if(mask[at+inner[i]]==3-target)front++;
                        if(mask[at+ring[i]]!=target)continue;
                        if(mask[at+outer[i]]==target||mask[at+inner[i]]==target){noise++;continue;}
                        if(!own&&i>16)continue;
                        hits++;
                        if(i>=10&&i<=22)left++;
                        if(i<=6||i>=26)right++;
                    }
                    if(hits<7||noise>3||Math.min(left,right)<2||(!own&&front<2))continue;
                    int score=3*hits+Math.min(left,right)-2*noise;
                    if(score>best){best=score;found=new DuelHud.Point(x,y);}
                }
            }
        }
        return found;
    }
    // A red ring over a blue one can leave only a thin cyan crescent
    // below the feet. Require a curved, isolated arc on the same floor.
    static DuelHud.Point crescent(byte[] mask,int w,int h,float fit,DuelHud.Point red){
        if(red==null)return null;
        int radius=Math.round(78*fit),top=red.y-Math.round(7*fit);
        int bottom=Math.min(h-1,red.y+Math.round(30*fit));
        int min=w,max=0,low=h,high=0,count=0;
        for(int y=top;y<=bottom;y++){
            for(int x=Math.max(0,red.x-radius);x<=Math.min(w-1,red.x+radius);x++){
                if(mask[y*w+x]!=1)continue;
                min=Math.min(min,x);max=Math.max(max,x);low=Math.min(low,y);high=Math.max(high,y);
                count++;
            }
        }
        if(count<24*fit*fit||max-min<32*fit||high-low<5*fit||high-low>26*fit)return null;
        int best=0;
        DuelHud.Point found=null;
        int step=Math.max(1,Math.round(2*fit));
        for(int x=red.x-Math.round(42*fit);x<=red.x+42*fit;x+=step)
            for(int y=high-Math.round(25*fit);y<=high-16*fit;y+=step){
                int hits=0,noise=0,first=w,last=0;
                for(int i=min;i<=max;i+=step){
                    float dx=(i-x)/(62*fit);
                    if(Math.abs(dx)>=1)continue;
                    int cy=y+Math.round(21*fit*(float)Math.sqrt(1-dx*dx));
                    if(cy<top||cy>bottom)continue;
                    boolean pixel=false;
                    for(int j=-step;j<=step;j++)if(cy+j<h&&mask[(cy+j)*w+i]==1)pixel=true;
                    if(!pixel)continue;
                    if(mask[(cy-4*step)*w+i]==1||cy+4*step<h&&mask[(cy+4*step)*w+i]==1)noise++;
                    first=Math.min(first,i);last=i;hits++;
                }
                if(last-first>=31*fit&&hits>=10&&noise<=2&&hits-noise>best){
                    best=hits-noise;found=new DuelHud.Point(x,y);
                }
            }
        return found;
    }
    // A fighter standing next to substitution can obscure the top of
    // both rings. Track a previously measured blue center only when an
    // extended lower curve is still exposed outside the button.
    static DuelHud.Point trackBlue(byte[] mask,int w,int h,float s,DuelHud.Point old){
        if(old==null)return null;
        int step=Math.max(1,Math.round(3*s)),span=Math.round(20*s);
        int best=0;
        DuelHud.Point found=null;
        for(float r=.9f*s;r<=1.16f*s;r*=1.1f){
            int[] arc=ellipse(w,59*r,20*r),out=ellipse(w,78*r,29*r),in=ellipse(w,44*r,12*r);
            int border=(int)Math.ceil(79*r);
            for(int y=Math.max(h/2,old.y-span);y<Math.min(h-30*r,old.y+span);y+=step){
                for(int x=Math.max(border,old.x-span);x<Math.min(w-border,old.x+span);x+=step){
                    int at=y*w+x,hits=0,first=32,last=0;
                    for(int i=0;i<=16;i++){
                        if(mask[at+arc[i]]!=1||mask[at+out[i]]==1||mask[at+in[i]]==1)continue;
                        hits++;first=Math.min(first,i);last=i;
                    }
                    if(hits<6||last-first<7)continue;
                    int score=hits*6+last-first-(Math.abs(x-old.x)+Math.abs(y-old.y))/step;
                    if(score>best){best=score;found=new DuelHud.Point(x,y);}
                }
            }
        }
        return found;
    }
    // A pair at the substitution key can leave only the right tip of
    // the red ellipse visible. Check both flanks of that tip outside
    // the key. The other side must meet the independently measured blue
    // arc. No old position or key color alone can supply an opponent.
    static DuelHud.Point besideSub(int[] p,int w,int h,float s,DuelHud.Point sub,DuelHud.Point self){
        if(sub==null||self==null||sub.x-self.x<28*s||sub.x-self.x>90*s
                ||Math.abs(sub.y-self.y)>32*s)return null;
        int step=Math.max(1,Math.round(2*s)),best=0;
        DuelHud.Point found=null;
        for(float r=.91f*s;r<=1.14f*s;r*=1.08f){
            int[] arc=ellipse(w,72*r,24*r),out=ellipse(w,89*r,32*r),dx=ellipse(0,72*r,0);
            int mx=(int)Math.ceil(90*r),my=(int)Math.ceil(33*r);
            int lo=Math.max(mx,Math.max(self.x+Math.round(18*s),sub.x-Math.round(28*s)));
            int hi=Math.min(w-1-mx,Math.min(self.x+Math.round(72*s),sub.x+Math.round(10*s)));
            for(int y=Math.max(my,self.y-Math.round(5*s));y<=Math.min(h-1-my,self.y+15*s);y+=step){
                for(int x=lo;x<=hi;x+=step){
                    int at=y*w+x,tip=0,above=0,below=0;
                    for(int j=-5;j<=5;j++){
                        int k=j&31;
                        if(x+dx[k]<sub.x+39*s
                                ||color(p[at+arc[k]])!=2||color(p[at+out[k]])==2)continue;
                        tip++;
                        if(j<0)above++;
                        if(j>0)below++;
                    }
                    if(tip<5||above<1||below<1)continue;
                    int blue=0,red=0;
                    for(int j=9;j<=15;j++){
                        int i=at+arc[j];
                        if(color(p[i-Math.round(7*s)*w])==1||color(p[i])==1)blue++;
                        if(color(p[i])==2)red++;
                    }
                    if(blue<2||red==0&&tip<7)continue;
                    int score=3*tip+blue+red;
                    if(score>best){best=score;found=new DuelHud.Point(x,y);}
                }
            }
        }
        return found;
    }
    // At the right wall the skill and punch buttons split the enemy ring.
    // Look below the controls for a warm core over a red elliptical arc.
    // The normal search masks these pixels to avoid matching the keys.
    static DuelHud.Point underKeys(int[] p,int w,int h,float s,DuelHud.Point punch,float size,DuelHud.Point self){
        int best=0,step=Math.max(2,Math.round(3*s));
        DuelHud.Point result=null;
        if(self==null)return null;
        for(float r=s*.85f;r<=s*1.2f;r*=1.1f){
            int[] arc=ellipse(w,72*r,24*r),out=ellipse(w,94*r,34*r),core=ellipse(w,27*r,8*r);
            int left=Math.max((int)Math.ceil(96*r),punch.x-Math.round(270*size));
            int right=Math.min(w-1-(int)Math.ceil(96*r),punch.x-Math.round(26*size));
            for(int y=punch.y+Math.round(18*size);y<h-Math.ceil(35*r);y+=step){
                for(int x=left;x<=right;x+=step){
                    int at=y*w+x,hit=0,a=0,b=0,warm=0;
                    for(int j=0;j<=16;j++){
                        if(color(p[at+arc[j]])!=2||color(p[at+out[j]])==2)continue;
                        if(j<=5)a++;
                        if(j>=11)b++;
                        hit++;
                    }
                    // The substitution icon can split the rim into a
                    // lower crescent touching blue and a separate red tip.
                    boolean overlap=Math.abs(y-self.y)<22*s&&x-self.x>18*s&&x-self.x<76*s
                            &&Math.abs(x-punch.x+250*size)<26*size&&a>=3&&b>=2;
                    boolean split=false;
                    if(x-self.x>125*s&&x<punch.x-140*size&&hit>=4){
                        int l=0,t=0;
                        for(int i=0;i<32;i++){
                            if(color(p[at+arc[i]])!=2||color(p[at+out[i]])==2)continue;
                            if(i>=13&&i<=19)l++;
                            if(i>=20&&i<=28)t++;
                        }
                        split=l>=3&&t>=2&&a>=1&&l+t+hit>=11;
                    }
                    if(!overlap&&!split&&(hit<8||a<2||b<2||x-self.x<=125*s))continue;
                    for(int k:core){
                        int c=p[at+k],red=c>>16&255,g=c>>8&255,blue=c&255;
                        if(red>216&&g>=130&&red-blue>75&&g-blue>32)warm++;
                    }
                    int score=hit*3+warm+Math.min(a,b);
                    if(overlap){
                        int blue=0;
                        for(int i=9;i<=14;i++){
                            int k=at+arc[i];
                            if(color(p[k])==2&&color(p[k-Math.round(6*s)*w])==1)blue++;
                        }
                        if(blue<2)continue;
                    }else if(warm<9)continue;
                    if(score>best){best=score;result=new DuelHud.Point(x,y);}
                }
            }
        }
        return result;
    }
    // A knockback at the right edge exposes two pieces of the red rim
    // in the gap between the upper skill and the ultimate. Exclude both
    // circular buttons and require separated bands with a clear outer edge.
    static DuelHud.Point wallArc(int[] p,int w,int h,float s,DuelHud.Point punch,float size){
        int step=Math.max(1,Math.round(2*s));
        int upperX=punch.x-Math.round(103*size),upperY=punch.y-Math.round(76*size);
        int ultX=punch.x+Math.round(8*size),ultY=punch.y-Math.round(136*size);
        int upperRadius=Math.round(45*size),ultRadius=Math.round(55*size);
        int top=-1,bottom=-1;
        int start=Math.max(h/2,punch.y-Math.round(150*size));
        int end=Math.min(h-1,punch.y-Math.round(68*size));
        for(int y=start;y<=end;y+=step){
            int run=0,longest=0;
            for(int x=Math.max(0,upperX);x<punch.x-Math.round(14*size);x+=step){
                int dx=x-upperX,dy=y-upperY,ux=x-ultX,uy=y-ultY;
                if(dx*dx+dy*dy<=upperRadius*upperRadius||ux*ux+uy*uy<=ultRadius*ultRadius
                        ||color(p[y*w+x])!=2)run=0;
                else longest=Math.max(longest,++run);
            }
            if(longest*step<13*s)continue;
            if(top<0)top=y;
            if(longest*step>=23*s)bottom=y;
        }
        if(top<0||bottom-top<28*s||bottom-top>60*s||end-bottom<5*s)return null;
        return new DuelHud.Point(punch.x-Math.round(20*size),(top+bottom)/2);
    }
    // Above our own ring, a red costume pattern and scattered red flecks
    // can form an arc against the yellow floor. Require a warm footprint
    // across the ring, not just points on the edge and bright sand inside.
    private static boolean warmFloor(int[] p,int w,int h,int x,int y,float s){
        int hot=0;
        for(int j=-20;j<=20;j+=4){
            int row=y+Math.round(j*s);
            if(row<0||row>=h)continue;
            for(int i=-68;i<=68;i+=4){
                int col=x+Math.round(i*s);
                if(col<0||col>=w)continue;
                int c=p[row*w+col],r=c>>16&255,g=c>>8&255,b=c&255;
                if(r>185&&r-g>50&&g-b>12&&++hot>=36)return true;
            }
        }
        return false;
    }
    static DuelHud.Point locate(boolean own,int[] p,byte[] mask,int w,int h,float fit,Sample sample){
        return locate(own,p,mask,w,h,fit,sample,null);
    }
    static DuelHud.Point locate(boolean own,int[] p,byte[] mask,int w,int h,float fit,Sample sample,DuelHud.Point self){
        float[] weights=own?BLUE:RED,f=new float[weights.length];
        float best=2.4f;
        DuelHud.Point found=null;
        int step=Math.max(2,Math.round(fit*4));
        // Test the original first twelve ring samples for 64 adjacent
        // centers together. A center needs two hits to pass the scalar test.
        int target=own?1:2;
        long[] bits=new long[(w*h+63)/64+1];
        for(int i=w*(h*2/5);i<w*h;i++)
            if(mask[i]==target)bits[i>>>6]|=1L<<(i&63);
        int columns=Math.max(1,64/step);
        long grid=0;
        for(int j=0;j<columns;j++)grid|=1L<<(j*step);
        for(float s=fit*.65f;s<=fit*1.21f;s*=1.085f){
            float dx=s*(own?59:72),dy=s*(own?20:24);
            int[] ring=ellipse(w,dx,dy),outside=ellipse(w,dx*1.37f,dy*1.37f);
            int[] inside=ellipse(w,dx*.60f,dy*.60f),core=ellipse(w,dx*.31f,dy*.31f);
            int m=(int)Math.ceil(102*s);
            for(int y=h/2+Math.round(10*fit);y<h-Math.ceil(35*s);y+=step){
                if(y<h/2+65*fit)continue;
                for(int base=m;base<w-m;base+=columns*step){
                    long once=0,twice=0;
                    for(int i=0;i<12;i++){
                        int start=y*w+base+ring[(i*7)%32],block=start>>>6,shift=start&63;
                        long match=bits[block]>>>shift;
                        if(shift!=0)match|=bits[block+1]<<(64-shift);
                        twice|=once&match;
                        once|=match;
                    }
                    for(long possible=twice&grid;possible!=0;possible&=possible-1){
                        int x=base+Long.numberOfTrailingZeros(possible);
                        if(x>=w-m)break;
                        int at=y*w+x,hits=0,left=0,contrast=0,inner=0,halo=0,clutter=0;
                        for(int i=0;i<32;i++){
                            int k=(i*7)%32;
                            if(mask[at+ring[k]]==target){
                                hits++;
                                if(k>8&&k<24)left++;
                                if(mask[at+outside[k]]!=target)contrast++;
                                if(mask[at+inside[k]]!=target)inner++;
                            }
                        }
                        if(hits<7)continue;
                        int glow=0,bright=0,warmth=0,arc=0,opposite=0;
                        for(int i=0;i<32;i++){
                            int c=p[at+core[i]],r=c>>16&255,g=c>>8&255,b=c&255;
                            if(own?b-r>18&&b-g>9:r>184&&g>133&&r-b>65&&g-b>32)glow++;
                            if(own?b>190&&b-r>58:r>225&&g>165&&g-b>46)bright++;
                            if(mask[at+inside[i]]==target)halo++;
                            if(mask[at+outside[i]]==target)clutter++;
                            if(!own){
                                int out=p[at+outside[i]];
                                warmth+=r-g-((out>>16&255)-(out>>8&255));
                                if(mask[at+ring[i]]==target){
                                    if(i<=16)arc++;
                                    if(mask[at+ring[(i+16)%32]]==target)opposite++;
                                }
                            }
                        }
                        f[0]=1;f[1]=hits/32f;f[2]=contrast/32f;f[3]=inner/32f;
                        f[4]=Math.min(left,hits-left)/16f;f[5]=glow/32f;f[6]=halo/32f;
                        f[7]=clutter/32f;f[8]=bright/32f;
                        if(!own){
                            f[9]=warmth/3200f;f[10]=arc/17f;f[11]=opposite/32f;
                        }
                        if(sample!=null)sample.consider(x,y,f);
                        float score=0;
                        for(int i=0;i<f.length;i++)score+=f[i]*weights[i];
                        if(!own){
                            float coreScore=0;
                            for(int i=0;i<RED_CORE.length;i++)coreScore+=f[i]*RED_CORE[i];
                            score=.6f*score+.4f*coreScore;
                            // A short red arc behind a nearby blue marker can
                            // survive a flash even when opposing arcs disappear.
                            if(self!=null&&Math.abs(x-self.x)<=155*fit&&Math.abs(y-self.y)<45*fit
                                    &&glow>=18&&bright>=10&&arc>=3&&Math.min(left,hits-left)>=2
                                    &&inner>=7&&halo<=3&&coreScore>=3&&score>0)
                                score=Math.max(score,2.41f);
                        }
                        if(score>best){
                            if(!own&&self!=null&&Math.abs(x-self.x)<175*fit&&y<self.y-35*fit
                                    &&!warmFloor(p,w,h,x,y,fit))continue;
                            best=score;found=new DuelHud.Point(x,y);
                        }
                    }
                }
            }
        }
        return found;
    }
}
