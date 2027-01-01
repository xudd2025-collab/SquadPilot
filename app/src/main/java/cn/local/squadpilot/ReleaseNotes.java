package cn.local.squadpilot;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;

/** Read only the changelog sections, never the installation guide or checksums. */
final class ReleaseNotes {
    enum Section {
        NEW("新增功能"), IMPROVED("优化"), FIXED("Bug 修复");
        final String title;
        Section(String title){this.title=title;}

        static Section heading(String line){
            String name=line.replaceFirst("^#+\\s*","").replace(" ","").toLowerCase(Locale.ROOT);
            return switch(name){
                case "新增功能","新增" -> NEW;
                case "优化","功能优化" -> IMPROVED;
                case "bug修复","问题修复","修复" -> FIXED;
                default -> null;
            };
        }
    }
    record Item(String title,String detail){}

    static EnumMap<Section,List<Item>> parse(String body){
        var sections=new EnumMap<Section,List<Item>>(Section.class);
        Section current=null;
        for(String raw:body.split("\n")){
            String line=raw.trim();
            if(line.startsWith("#")){
                current=Section.heading(line);
                continue;
            }
            if(current==null||!(line.startsWith("- ")||line.startsWith("* ")))continue;
            String text=line.substring(2).trim();
            if(text.isEmpty())continue;
            var items=sections.computeIfAbsent(current,k->new ArrayList<>());
            if(items.size()>=20)continue;
            if(text.length()>300)text=text.substring(0,300)+"…";
            int end=text.startsWith("**")?text.indexOf("**",2):-1;
            if(end>2)items.add(new Item(text.substring(2,end),text.substring(end+2).replaceFirst("^[\\s　。:：]+","")));
            else items.add(new Item("",text));
        }
        return sections;
    }
}
