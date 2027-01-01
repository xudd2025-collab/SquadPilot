package cn.local.squadpilot;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.zip.GZIPOutputStream;
import cn.local.squadpilot.UpdateTransfer.Asset;

/** Offline transport checks. Optionally supply an old APK and the next signed APK. */
final class CheckUpdateTransfer {
    private static final String URL="https://github.com/example/release.apk";
    private static final int MIB=1024*1024;
    private static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static String digest(byte[] data)throws Exception{
        return "sha256:"+HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    }
    private static class Response extends HttpURLConnection {
        final byte[] data;
        boolean full,wrong;
        int start,end;
        Response(String url,byte[] data)throws IOException{super(new URL(url));this.data=data;}
        @Override public int getResponseCode(){
            String range=getRequestProperty("Range");
            if(full||range==null){start=0;end=data.length;return 200;}
            String[] bounds=range.substring(6).split("-");
            start=Integer.parseInt(bounds[0]);
            end=Integer.parseInt(bounds[1])+1;
            return 206;
        }
        @Override public long getContentLengthLong(){return end-start;}
        @Override public String getHeaderField(String key){
            return "bytes "+(wrong?start+1:start)+"-"+(end-1)+"/"+data.length;
        }
        @Override public InputStream getInputStream(){
            return new ByteArrayInputStream(data,start,end-start);
        }
        @Override public void connect(){}
        @Override public void disconnect(){}
        @Override public boolean usingProxy(){return false;}
    }
    private final Path base,tmp;
    private final byte[] target;
    private final String hash;
    private final AtomicBoolean stop=new AtomicBoolean();
    private int downloaded,verified;
    private CheckUpdateTransfer(Path dir,byte[] source,byte[] target)throws Exception{
        this.target=target;
        hash=digest(target);
        base=Files.write(dir.resolve("installed.apk"),source);
        tmp=dir.resolve("update.apk");
    }
    private boolean download(UpdateTransfer.Opener opener,String digest,boolean accept)throws Exception{
        downloaded=verified=0;
        try(var transfer=new UpdateTransfer(stop::get,opener)){
            boolean ok=transfer.download(new Asset(URL,target.length,digest),null,base.toFile(),tmp.toFile(),
                (n,total,rate)->{
                    require(n>=0&&n<=total&&total<=target.length&&rate>=0,"invalid progress");
                    downloaded=n;
                },file->{verified++;return accept;});
            if(ok)require(Arrays.equals(target,Files.readAllBytes(tmp)),"APK did not match byte for byte");
            return ok;
        }
    }
    private void verifyReuse()throws Exception{
        require(download(url->new Response(url,target),hash,true),"reuse failed");
        require(downloaded==4*MIB&&verified==1,"did not reuse middle");
        System.out.println("Recreated "+target.length+" bytes with "+downloaded+" useful bytes transferred");
    }
    private void compressed(byte[] packed,String packedDigest,boolean available,boolean expectSuccess)throws Exception{
        var archive=new Asset(URL+".gz",packed.length,packedDigest);
        AtomicInteger requests=new AtomicInteger();
        verified=0;
        try(var transfer=new UpdateTransfer(()->false,url->{
            if(url.endsWith(".gz")){
                requests.incrementAndGet();
                return new Response(url,packed);
            }
            if(!available)throw new IOException("APK offline");
            return new Response(url,target);
        })){
            boolean ok=transfer.download(new Asset(URL,target.length,hash),archive,null,tmp.toFile(),
                (n,total,rate)->downloaded=n,f->{verified++;return true;});
            require(requests.get()>0&&ok==expectSuccess,"compressed result");
            require(verified==(ok?1:0),"verification order");
            if(ok)require(Arrays.equals(target,Files.readAllBytes(tmp)),"decompressed APK");
        }
        try(var files=Files.list(tmp.getParent())){
            require(files.noneMatch(f->f.toString().endsWith(".gz")),"stale archive");
        }
    }
    private static byte[] gzip(byte[] data)throws IOException{
        var out=new ByteArrayOutputStream();
        try(var stream=new GZIPOutputStream(out)){stream.write(data);}
        return out.toByteArray();
    }
    private void automatic(byte[] packed)throws Exception{
        var archive=new Asset(URL+".gz",packed.length,digest(packed));
        var apk=new Asset(URL,target.length,hash);
        for(boolean changed:new boolean[]{false,true}){
            if(changed)try(var file=new RandomAccessFile(base.toFile(),"rw")){
                file.seek(5*MIB);
                int b=file.read();
                file.seek(5*MIB);
                file.write(b^1);
            }
            AtomicInteger requests=new AtomicInteger();
            try(var transfer=new UpdateTransfer(()->false,url->{
                if(!url.endsWith(".gz"))return new Response(url,target);
                requests.incrementAndGet();
                return new Response(url,packed);
            })){
                require(transfer.download(apk,archive,base.toFile(),tmp.toFile(),
                    (n,total,rate)->downloaded=n,f->true),"auto update");
                require(Arrays.equals(target,Files.readAllBytes(tmp)),"auto APK");
                require((requests.get()>0)==changed,"archive used out of order");
                require(downloaded==(changed?packed.length:4*MIB),"auto transfer size");
            }
        }
        System.out.println("Delta first, then compressed download if local bytes differ");
    }
    private void archiveTests()throws Exception{
        byte[] packed=gzip(target);
        compressed(packed,digest(packed),false,true);
        require(downloaded==packed.length,"compressed size");
        compressed(packed,"sha256:"+"0".repeat(64),false,false);
        byte[] larger=gzip(Arrays.copyOf(target,target.length+1));
        compressed(larger,digest(larger),false,false);
        byte[] other=target.clone();
        other[300]^=1;
        byte[] different=gzip(other);
        compressed(different,digest(different),false,false);
        byte[] truncated=Arrays.copyOf(packed,packed.length-10);
        compressed(truncated,digest(truncated),true,true);
        require(downloaded==target.length,"fall back to APK");
        System.out.println("Gzip, hash, size limit, cleanup and raw APK fallback passed");
    }
    private void tests()throws Exception{
        verifyReuse();
        // Both boundary samples still match. The full digest must detect a changed middle.
        try(var out=new RandomAccessFile(base.toFile(),"rw")){
            out.seek(5*MIB);
            int b=out.read();
            out.seek(5*MIB);
            out.write(b^1);
        }
        AtomicInteger fullRequests=new AtomicInteger();
        require(download(url->new Response(url,target){
            @Override public InputStream getInputStream(){
                if(getRequestProperty("Range")==null)fullRequests.incrementAndGet();
                return super.getInputStream();
            }
        },hash,true)&&downloaded==target.length&&verified==1&&fullRequests.get()==0,"fill only gap");
        Files.write(base,new byte[0]);
        require(download(url->new Response(url,target),hash,true)&&downloaded==target.length,"missing base");
        require(download(url->new Response(url,target){{full=true;}},hash,true),"HTTP 200 fallback");
        require(download(url->new Response(url,target){{wrong=true;}},hash,true),"wrong Content-Range");
        AtomicBoolean dropped=new AtomicBoolean(),resumed=new AtomicBoolean();
        require(download(url->new Response(url,target){
            @Override public InputStream getInputStream(){
                if(start==65536&&dropped.compareAndSet(false,true))return new ByteArrayInputStream(data,start,733);
                if(start==65536+733)resumed.set(true);
                return super.getInputStream();
            }
        },"",true)&&dropped.get()&&resumed.get(),"resume at exact offset");
        require(!download(url->new Response(url,target),hash,false)&&verified==1,"signature rejected");
        require(!download(url->new Response(url,target),"sha256:"+"0".repeat(64),true)&&verified==0,"bad hash");
        try(var transfer=new UpdateTransfer(stop::get,url->new Response(url,
                (url.equals(URL)?"origin":"proxy").getBytes()))){
            require("origin".equals(transfer.latest(URL,text->text)),"prefer current metadata");
            require("proxy".equals(transfer.latest(URL,text->{
                if(text.equals("origin"))throw new IOException();
                return text;
            })),"API fallback");
        }
        try{
            download(url->new Response(url,target){
                @Override public InputStream getInputStream(){
                    if(start>0)stop.set(true);
                    return super.getInputStream();
                }
            },hash,true);
            throw new AssertionError("did not cancel");
        }catch(InterruptedIOException expected){require(verified==0,"verified after cancel");}
        System.out.println("Update transport checks passed");
    }
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("squad-update-");
        try{
            byte[] target=new byte[10*MIB+47];
            new Random(7).nextBytes(target);
            target[0]='P';target[1]='K';target[2]=3;target[3]=4;
            byte[] base=Arrays.copyOfRange(target,32768,target.length);
            new CheckUpdateTransfer(dir,base,target).tests();
            Arrays.fill(target,MIB,target.length,(byte)0);
            new CheckUpdateTransfer(dir,base,target).archiveTests();
            if(args.length>=2){
                var check=new CheckUpdateTransfer(dir,Files.readAllBytes(Path.of(args[0])),
                    Files.readAllBytes(Path.of(args[1])));
                check.verifyReuse();
                if(args.length==3){
                    byte[] archive=Files.readAllBytes(Path.of(args[2]));
                    check.automatic(archive);
                    check.compressed(archive,digest(archive),false,true);
                    System.out.println("Real archive restored byte for byte from "+check.downloaded+" bytes");
                }
            }
        }finally{
            Files.deleteIfExists(dir.resolve("installed.apk"));
            Files.deleteIfExists(dir.resolve("update.apk"));
            Files.deleteIfExists(dir);
        }
    }
}
