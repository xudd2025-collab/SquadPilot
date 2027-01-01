package cn.local.squadpilot;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import java.util.zip.GZIPInputStream;

/** One update operation. Only public release URLs are sent to the mirrors. */
final class UpdateTransfer implements AutoCloseable {
    static final int MAX_APK=200*1024*1024;
    private static final int SAMPLE=64*1024, MIB=1024*1024, PARTS=4;
    private static final String DIRECT="", PROXY="https://gh-proxy.com/";
    private static final List<String> SOURCES=Arrays.asList(DIRECT,"https://gh-proxy.org/",PROXY,"https://ghproxy.net/");
    private final ExecutorService probes=Executors.newFixedThreadPool(SOURCES.size());
    private final Semaphore retesting=new Semaphore(1);
    private final BooleanSupplier cancelled;
    private final Opener opener;
    private long lastTime;
    private int received,lastBytes,total;

    interface Opener { HttpURLConnection open(String url) throws IOException; }
    interface Decoder<T> { T parse(String json) throws Exception; }
    interface Progress { void update(int bytes,int total,int bytesPerSecond); }
    record Asset(String url,int size,String digest){
        Asset{
            if(size<4||size>MAX_APK)throw new IllegalArgumentException("Invalid release size");
            if(!digest.isEmpty()&&!digest.matches("sha256:[a-fA-F0-9]{64}"))
                throw new IllegalArgumentException("Invalid release digest");
        }
    }
    private interface Request<T> { T get(String prefix) throws Exception; }
    private record Result<T>(String prefix,T value){}
    private record Sample(byte[] data,boolean ranged){}

    UpdateTransfer(BooleanSupplier cancelled){
        this(cancelled,url->(HttpURLConnection)new URL(url).openConnection());
    }
    UpdateTransfer(BooleanSupplier cancelled,Opener opener){
        this.cancelled=cancelled;
        this.opener=opener;
    }
    @Override public void close(){probes.shutdownNow();}
    private void check()throws InterruptedIOException{
        if(cancelled.getAsBoolean()||Thread.currentThread().isInterrupted())throw new InterruptedIOException();
    }
    private HttpURLConnection connect(String url,int start,int end,int size)throws IOException{
        check();
        HttpURLConnection c=opener.open(url);
        try{
            c.setConnectTimeout(4500);
            c.setReadTimeout(6500);
            c.setUseCaches(false);
            c.setRequestProperty("User-Agent","SquadPilot-Updater");
            c.setRequestProperty("Accept-Encoding","identity");
            if(start>=0)c.setRequestProperty("Range","bytes="+start+"-"+(end-1));
            int code=c.getResponseCode();
            if(!"https".equals(c.getURL().getProtocol()))throw new IOException();
            long length=c.getContentLengthLong();
            if(start>=0&&code==206){
                String range="bytes "+start+"-"+(end-1)+"/"+size;
                if(!range.equals(c.getHeaderField("Content-Range"))||(length>=0&&length!=end-start))
                    throw new IOException("Wrong APK range");
            }else if(code!=200||start>0||(size>0&&length>=0&&length!=size)){
                throw new IOException("Unexpected update response");
            }
            return c;
        }catch(IOException|RuntimeException e){c.disconnect();throw e;}
    }

    // Give a preferred response a short grace period, retaining the first usable fallback.
    private <T> Result<T> first(List<String> routes,Predicate<Result<T>> prefer,int graceMs,Request<T> request)throws IOException{
        var queue=new ExecutorCompletionService<Result<T>>(probes);
        var pending=new ArrayList<Future<Result<T>>>();
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);
        Result<T> cached=null;
        try{
            for(String prefix:routes)pending.add(queue.submit(()->new Result<>(prefix,request.get(prefix))));
            while(!pending.isEmpty()){
                check();
                long left=until-System.nanoTime();
                if(left<=0)break;
                var done=queue.poll(Math.min(left,200_000_000L),TimeUnit.NANOSECONDS);
                if(done==null)continue;
                pending.remove(done);
                try{
                    var result=done.get();
                    if(prefer.test(result))return result;
                    if(cached==null)cached=result;
                    until=Math.min(until,System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(graceMs));
                }catch(ExecutionException ignored){}
            }
            if(cached!=null)return cached;
            throw new IOException("No usable update source");
        }catch(InterruptedException e){
            Thread.currentThread().interrupt();
            throw new InterruptedIOException();
        }finally{for(var future:pending)future.cancel(true);}
    }
    <T> T latest(String api,Decoder<T> decoder)throws IOException{
        return this.<T>first(Arrays.asList(DIRECT,PROXY),r->r.prefix.isEmpty(),500,prefix->{
            HttpURLConnection c=connect(prefix+api,-1,0,0);
            try(InputStream in=c.getInputStream()){
                var out=new ByteArrayOutputStream();
                byte[] buffer=new byte[8192];
                for(int n;(n=in.read(buffer))!=-1;){
                    check();
                    if(out.size()+n>512*1024)throw new IOException();
                    out.write(buffer,0,n);
                }
                return decoder.parse(new String(out.toByteArray(),StandardCharsets.UTF_8));
            }finally{c.disconnect();}
        }).value;
    }
    private Result<Sample> sample(String url,int start,int end,int size)throws IOException{
        int count=Math.min(SAMPLE,end-start);
        return first(SOURCES,r->r.value.ranged,2000,prefix->{
            HttpURLConnection c=connect(prefix+url,start,start+count,size);
            try(InputStream in=c.getInputStream()){
                byte[] bytes=new byte[count];
                for(int pos=0;pos<count;){
                    check();
                    int n=in.read(bytes,pos,count-pos);
                    if(n<0)throw new EOFException();
                    pos+=n;
                }
                if(start==0){
                    boolean valid=url.endsWith(".gz")?bytes[0]==31&&bytes[1]==(byte)139&&bytes[2]==8:
                        bytes[0]=='P'&&bytes[1]=='K'&&bytes[2]==3&&bytes[3]==4;
                    if(!valid)throw new IOException("Unexpected file format");
                }
                return new Sample(bytes,c.getResponseCode()==206);
            }finally{c.disconnect();}
        });
    }
    private static List<String> preferred(String prefix){
        var order=new ArrayList<>(SOURCES);
        order.remove(prefix);
        order.add(0,prefix);
        return order;
    }
    private synchronized void report(Progress progress,int count){
        received+=count;
        long now=System.nanoTime(),elapsed=now-lastTime;
        if(elapsed<400_000_000L&&count>0&&received<total)return;
        int rate=elapsed>0?(int)Math.min(Integer.MAX_VALUE,(received-lastBytes)*1_000_000_000L/elapsed):0;
        lastTime=now;
        lastBytes=received;
        progress.update(received,total,rate);
    }
    // Each writer owns a disjoint half-open interval. On a retry, retain its file offset.
    private void part(String url,int size,File file,int start,int end,String winner,Progress progress)throws IOException{
        var routes=preferred(winner);
        routes.add(winner); // One retry if only one source supports ranges.
        int testsLeft=2;
        try(var out=new RandomAccessFile(file,"rw")){
            out.seek(start);
            byte[] buffer=new byte[32768];
            while(start<end){
                check();
                if(routes.isEmpty())throw new IOException("Incomplete APK range");
                String prefix=routes.remove(0);
                int before=start;
                HttpURLConnection c=null;
                try{
                    c=connect(prefix+url,start,end,size);
                    try(InputStream in=c.getInputStream()){
                        long since=System.nanoTime();
                        while(start<end){
                            int n=in.read(buffer,0,Math.min(buffer.length,end-start));
                            check();
                            if(n<0)throw new EOFException();
                            out.write(buffer,0,n);
                            start+=n;
                            report(progress,n);
                            long elapsed=System.nanoTime()-since;
                            if(elapsed>=8_000_000_000L){
                                if(testsLeft>0&&end-start>SAMPLE&&(start-before)*1_000_000_000L<32768L*elapsed)break;
                                since=System.nanoTime();
                                before=start;
                            }
                        }
                    }
                }catch(IOException e){check();}
                finally{if(c!=null)c.disconnect();}
                // If multiple parts stall together only one runs a race. The others can
                // move to their next source immediately, without waiting in the probe pool.
                if(start<end&&testsLeft>0&&retesting.tryAcquire()){
                    testsLeft--;
                    try{
                        var next=sample(url,start,end,size);
                        out.write(next.value.data);
                        start+=next.value.data.length;
                        report(progress,next.value.data.length);
                        routes=preferred(next.prefix);
                    }catch(IOException e){check();}
                    finally{retesting.release();}
                }
            }
        }
    }
    private record Range(int start,int end){}
    private void parallel(String url,int size,File file,String source,Progress progress,Range... ranges)throws IOException{
        var jobs=new ArrayList<Callable<Void>>();
        for(Range r:ranges){
            if(r.start==r.end)continue;
            jobs.add(()->{part(url,size,file,r.start,r.end,source,progress);return null;});
        }
        if(jobs.isEmpty())return;
        ExecutorService pool=Executors.newFixedThreadPool(jobs.size());
        try{
            for(var job:pool.invokeAll(jobs))job.get();
        }catch(ExecutionException e){throw new IOException(e.getCause());}
        catch(InterruptedException e){Thread.currentThread().interrupt();throw new InterruptedIOException();}
        finally{pool.shutdownNow();}
    }
    private static Range[] split(int from,int to){
        int parts=Math.min(PARTS,1+(to-from)/(2*MIB));
        Range[] ranges=new Range[parts];
        for(int i=0;i<parts;i++)ranges[i]=new Range(from+(to-from)*i/parts,from+(to-from)*(i+1)/parts);
        return ranges;
    }
    // Most of our APK is unchanged native OCR code and models between the DEX and resources.
    // Match both ends to allow for shifts in ZIP offsets. Only the full release hash can
    // establish a match. A miss costs no extra network data: fetch just the remaining gap.
    private boolean reuse(File installed,File file,int start,int end)throws IOException{
        try(var old=new RandomAccessFile(installed,"r");var out=new RandomAccessFile(file,"rw")){
            int gap=end-start;
            if(old.length()<gap+128||old.length()>MAX_APK)return false;
            byte[] left=new byte[64],right=new byte[64],test=new byte[64];
            out.seek(start-left.length);
            out.readFully(left);
            out.seek(end);
            out.readFully(right);
            int from=Math.max(0,start-MIB-left.length);
            int to=(int)Math.min(start+MIB,old.length()-gap-right.length);
            if(to<from+left.length)return false;
            byte[] window=new byte[to-from];
            old.seek(from);
            old.readFully(window);
            int candidates=0;
            search:for(int i=0;i<=window.length-left.length;i++){
                if(window[i]!=left[0])continue;
                for(int j=1;j<left.length;j++)if(window[i+j]!=left[j])continue search;
                if(++candidates>16)return false;
                int offset=from+i+left.length;
                old.seek(offset+gap);
                old.readFully(test);
                if(!Arrays.equals(test,right))continue;
                old.seek(offset);
                out.seek(start);
                byte[] buffer=new byte[SAMPLE];
                while(gap>0){
                    check();
                    int n=Math.min(gap,buffer.length);
                    old.readFully(buffer,0,n);
                    out.write(buffer,0,n);
                    gap-=n;
                }
                return true;
            }
        }catch(IOException e){check();}
        return false;
    }
    private void begin(File file,byte[] sample,int size,Progress progress)throws IOException{
        try(var out=new FileOutputStream(file)){out.write(sample);}
        total=size;
        received=lastBytes=sample.length;
        lastTime=System.nanoTime();
        progress.update(received,total,0);
    }
    private void whole(String url,int size,File file,Progress progress,boolean hasAlternative)throws IOException{
        HttpURLConnection c=connect(url,-1,0,size);
        try(InputStream in=c.getInputStream();var out=new FileOutputStream(file)){
            received=lastBytes=0;
            total=size;
            report(progress,0);
            byte[] buffer=new byte[32768];
            int left=size;
            long since=System.nanoTime();
            for(int n;(n=in.read(buffer))!=-1;){
                check();
                if((left-=n)<0)throw new IOException();
                out.write(buffer,0,n);
                report(progress,n);
                long elapsed=System.nanoTime()-since;
                if(hasAlternative&&received<MIB&&left>MIB&&elapsed>=8_000_000_000L
                        &&received*1_000_000_000L<32768L*elapsed)throw new IOException("Slow APK source");
            }
            if(left!=0)throw new EOFException();
        }finally{c.disconnect();}
    }
    private boolean matches(File file,int size,String digest)throws IOException{
        check();
        if(file.length()!=size)return false;
        if(!digest.isEmpty()){
            MessageDigest hash;
            try{hash=MessageDigest.getInstance("SHA-256");}
            catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
            try(InputStream in=new FileInputStream(file)){
                byte[] buffer=new byte[65536];
                for(int n;(n=in.read(buffer))!=-1;){check();hash.update(buffer,0,n);}
            }
            StringBuilder actual=new StringBuilder("sha256:");
            for(byte b:hash.digest())actual.append(Integer.toHexString((b&255)+256).substring(1));
            if(!digest.equalsIgnoreCase(actual.toString()))return false;
        }
        return true;
    }
    private boolean fetch(Asset asset,File file,Result<Sample> best,boolean edges,Progress progress,Predicate<File> verify)throws IOException{
        String url=asset.url,digest=asset.digest;
        int size=asset.size;
        List<String> fallback=SOURCES;
        try{
            if(best==null)best=sample(url,0,size,size);
            if(best.value.ranged){
                if(edges){
                    total=size;
                    received=lastBytes=4*MIB;
                    report(progress,0);
                }else begin(file,best.value.data,size,progress);
                Range[] ranges=edges?split(3*MIB,size-MIB):split(best.value.data.length,size);
                parallel(url,size,file,best.prefix,progress,ranges);
                if(matches(file,size,digest)){
                    if(verify.test(file))return true;
                    if(!digest.isEmpty())return false;
                }else if(url.endsWith(".gz"))return false;
            }else fallback=preferred(best.prefix);
        }catch(IOException e){check();}
        // Servers without range support and invalid mixed downloads get a clean full request.
        int mismatches=0;
        for(int i=0;i<fallback.size();i++){
            check();
            try{
                whole(fallback.get(i)+url,size,file,progress,i+1<fallback.size());
                if(matches(file,size,digest)){
                    if(verify.test(file))return true;
                    if(!digest.isEmpty())return false;
                }else if(url.endsWith(".gz")||++mismatches>=2)return false;
            }catch(IOException e){check();}
        }
        return false;
    }
    private void inflate(File packed,File file,int size)throws IOException{
        try(var raw=new FileInputStream(packed);var in=new GZIPInputStream(raw,SAMPLE);
                var out=new FileOutputStream(file)){
            byte[] buffer=new byte[SAMPLE];
            for(int n;(n=in.read(buffer))!=-1;){
                check();
                if((size-=n)<0)throw new IOException("APK exceeds release size");
                out.write(buffer,0,n);
            }
            if(size!=0)throw new EOFException();
        }
    }
    boolean download(Asset apk,Asset gzip,File installed,File file,Progress progress,Predicate<File> verify)throws IOException{
        Result<Sample> best=null;
        boolean edges=false;
        if(!apk.digest.isEmpty()&&apk.size>8*MIB&&installed!=null&&installed.length()>=apk.size-4*MIB+128){
            try{
                best=sample(apk.url,0,apk.size,apk.size);
                if(best.value.ranged){
                    begin(file,best.value.data,4*MIB,progress);
                    parallel(apk.url,apk.size,file,best.prefix,progress,new Range(SAMPLE,MIB),
                        new Range(MIB,2*MIB),new Range(2*MIB,3*MIB),new Range(apk.size-MIB,apk.size));
                    edges=true;
                    if(reuse(installed,file,3*MIB,apk.size-MIB)&&matches(file,apk.size,apk.digest))
                        return verify.test(file);
                }
            }catch(IOException e){check();}
        }
        // A compressed release is optional. Check both digests before trusting the result.
        if(gzip!=null&&!apk.digest.isEmpty()&&!gzip.digest.isEmpty()&&gzip.size<apk.size-(edges?4*MIB:0)){
            File packed=null;
            try{
                packed=File.createTempFile("release-",".gz",file.getParentFile());
                progress.update(0,gzip.size,0);
                if(fetch(gzip,packed,null,false,progress,f->true)){
                    edges=false;
                    inflate(packed,file,apk.size);
                    if(matches(file,apk.size,apk.digest))return verify.test(file);
                }
            }catch(IOException e){check();}
            finally{if(packed!=null)packed.delete();}
        }
        return fetch(apk,file,best,edges,progress,verify);
    }
}
