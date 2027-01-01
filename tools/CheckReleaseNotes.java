package cn.local.squadpilot;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import static cn.local.squadpilot.ReleaseNotes.Section.*;

public final class CheckReleaseNotes {
    private static void require(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }
    public static void main(String[] args)throws Exception{
        var notes=ReleaseNotes.parse(Files.readString(Path.of("docs/v0.0.6.md")));
        require(new ArrayList<>(notes.keySet()).equals(List.of(NEW,IMPROVED,FIXED)),"section order");
        require(notes.get(NEW).size()==3&&notes.get(IMPROVED).size()==3&&notes.get(FIXED).size()==2,"item counts");
        require(notes.get(NEW).get(0).title().equals("排行榜"),"title");
        require(notes.get(IMPROVED).get(0).detail().startsWith("分开"),"full-width gap");
        require(notes.get(FIXED).get(0).detail().contains("100 抽"),"fix detail");
        require(!notes.toString().contains("**")&&!notes.toString().contains(".apk"),"markdown or assets leaked");
        var old=ReleaseNotes.parse(Files.readString(Path.of("docs/v0.0.5.md")));
        require(new ArrayList<>(old.keySet()).equals(List.of(NEW,FIXED)),"old format");
        require(old.get(FIXED).size()==3&&old.get(FIXED).get(0).detail().startsWith("未勾选"),"old punctuation");
        var mixed=ReleaseNotes.parse("## BUG修复\r\n- 甲\r\n## 优化\r\n* 乙\r\n## 安装\r\n- 忽略\r\n## 修复\r\n- 丙");
        require(mixed.get(FIXED).size()==2&&mixed.get(IMPROVED).size()==1,"merged sections");
        require(mixed.get(IMPROVED).get(0).detail().equals("乙"),"plain item");
        require(ReleaseNotes.parse("").isEmpty()&&ReleaseNotes.parse("# 版本\n## 优化\n## 下载\n- 文件").isEmpty(),"empty");
        require(ReleaseNotes.parse("## 新增\n"+("- "+"长".repeat(500)+"\n").repeat(100)).get(NEW).size()==20,"bounded list");
        System.out.println("Release notes checks passed");
    }
}
