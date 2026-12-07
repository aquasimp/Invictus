package college.invictus.web;

import college.invictus.data.EventStore;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import org.springframework.web.util.HtmlUtils;

public final class Ui {
    private Ui() {}
    public static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    public static String esc(Object value) { return value == null ? "" : HtmlUtils.htmlEscape(value.toString()); }
    public static String date(Instant t, String pattern) {
        return DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH).withZone(ZONE).format(t);
    }
    private static final Map<String,String> PATHS = Map.ofEntries(
        Map.entry("overview","M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z"),
        Map.entry("teams","M16 21v-2a4 4 0 0 0-4-4H7a4 4 0 0 0-4 4v2 M13 7a4 4 0 1 1-8 0a4 4 0 1 1 8 0 M17 4a4 4 0 0 1 0 7 M21 20v-2a4 4 0 0 0-3-4"),
        Map.entry("projects","M3 7V5h7l2 3h9v12H3z"),
        Map.entry("board","M3 20h18 M5 16v-5h3v5 M11 16V4h3v12 M17 16V8h3v8"),
        Map.entry("pass","M3 6h18v4a2 2 0 0 0 0 4v4H3v-4a2 2 0 0 0 0-4z M15 7v2m0 3v1m0 3v1"),
        Map.entry("clock","M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0 M12 6v6l4 2"),
        Map.entry("pin","M19 10c0 5-7 11-7 11S5 15 5 10a7 7 0 1 1 14 0 M14 10a2 2 0 1 1-4 0a2 2 0 1 1 4 0"),
        Map.entry("calendar","M3 6h18v15H3z M3 10h18 M7 3v5m10-5v5"),
        Map.entry("arrow","M4 12h15m-6-6 6 6-6 6"),
        Map.entry("up","M6 18 18 6 M7 6h11v11"),
        Map.entry("flag","M5 21V4m0 1c5-5 9 4 15-1v10c-6 5-10-4-15 1"),
        Map.entry("check","m5 12 4 4L19 6"),
        Map.entry("notice","M4 10h5l10-5v14l-10-5H4z M7 14l2 6h3l-2-6"),
        Map.entry("award","M17 9A5 5 0 1 1 7 9a5 5 0 1 1 10 0 M8 13 6 22l6-3 6 3-2-9"),
        Map.entry("user","M16 7a4 4 0 1 1-8 0a4 4 0 1 1 8 0 M4 21v-2a5 5 0 0 1 5-5h6a5 5 0 0 1 5 5v2"),
        Map.entry("bolt","m13 2-9 12h7l-1 8 10-13h-8z"),
        Map.entry("menu","M3 6h18 M3 12h18 M3 18h18"),
        Map.entry("settings","M3 6h6m5 0h7 M3 12h11m5 0h2 M3 18h2m5 0h11 M9 3v6m5 0v6m-9 0v6")
    );
    public static String icon(String key) {
        return "<svg class='icon' viewBox='0 0 24 24' fill='none' stroke='currentColor' stroke-width='1.65' stroke-linecap='round' stroke-linejoin='round' aria-hidden='true'><path d='"+PATHS.getOrDefault(key,PATHS.get("flag"))+"'/></svg>";
    }
    static String nav(String path,String key,String label,String active) {
        return "<a class='nav "+(label.equals(active)?"selected":"")+"' href='"+path+"'>"+icon(key)+label+"</a>";
    }
    static String brand() {
        return "<a class='brand' href='/' aria-label='Invictus overview'><span class='brandmark'><i></i><i></i><i></i></span>Invictus<span class='brand-dot'>.</span></a>";
    }
    public static String layout(String active,String title,String subtitle,String content,String navigation,String identity,String topAction) {
        return "<!doctype html><html lang='en'><head><meta charset='utf-8'><meta name='viewport' content='width=device-width, initial-scale=1'><title>"+esc(title)+" · Invictus</title><link rel='stylesheet' href='/style.css'></head><body>"+
            "<a href='#main' class='skip'>Skip to content</a><input type='checkbox' id='menutoggle' class='menutoggle'><aside>"+brand()+
            "<div class='event-switch'><span class='event-icon'>"+icon("flag")+"</span><div><strong>Campus Hackathon</strong><small>Event workspace</small></div></div><div class='navscroll'>"+navigation+"</div><div class='identity'>"+identity+"</div></aside>"+
            "<label class='scrim' for='menutoggle' aria-label='Close navigation'></label><div class='workspace'><header><label class='menu' for='menutoggle' aria-label='Open navigation'>"+icon("menu")+"</label><span class='breadcrumb'>Workspace <b>/</b> <strong>"+esc(active)+"</strong></span>"+topAction+"</header><main id='main'><div class='pageheading'><div><h1>"+esc(title)+"</h1><p>"+esc(subtitle)+"</p></div></div>"+
            content+"</main><footer>Invictus <span>Campus hackathon workspace</span></footer></div></body></html>";
    }
    public static String publicNav(String active) {
        return "<div class='navlabel'>Workspace</div>"+nav("/","overview","Overview",active)+nav("/teams","teams","Teams",active)+nav("/projects","projects","Projects",active)+nav("/leaderboard","board","Leaderboard",active)+
            "<div class='navlabel'>Event desk</div>"+nav("/schedule","calendar","Schedule",active)+nav("/announcements","notice","Announcements",active)+nav("/certificates","award","Certificates",active);
    }
    static String stat(String icon,String color,int value,String label) {
        return "<div class='stat'><span class='tile "+color+"'>"+icon(icon)+"</span><div><strong>"+value+"</strong><span>"+label+"</span></div></div>";
    }
    static String timeline(EventStore.Event e, Instant now) {
        String second = now.isBefore(e.deadline()) ? "In progress" : "Complete";
        return "<div class='timeline'>"+step("done","Check-in opens",date(e.opens(),"dd MMM · h:mm a")+" IST","Complete")+
            step(second.equals("Complete")?"done":"current","Build sprint", "Teams design, build and submit",second)+
            step(now.isBefore(e.deadline())?"":"done","Submission deadline",date(e.deadline(),"dd MMM · h:mm a")+" IST",now.isBefore(e.deadline())?"Upcoming":"Complete")+
            step(e.published()==null?"":"done","Results & certificates",e.published()==null?"After panel review":date(e.published(),"dd MMM · h:mm a")+" IST",e.published()==null?"Pending":"Published")+"</div>";
    }
    private static String step(String cls,String title,String detail,String badge) {
        return "<div class='step "+cls+"'><i>"+(cls.equals("done")?icon("check"):"")+"</i><div><strong>"+title+"</strong><small>"+detail+"</small></div><span class='stepbadge'>"+badge+"</span></div>";
    }
    static String notices(java.util.List<EventStore.Bulletin> list) {
        if(list.isEmpty()) return "<p class='empty'>Event updates will appear here.</p>";
        StringBuilder html = new StringBuilder();
        for(var b:list) html.append("<article class='notice'><div class='notice-meta'><span class='tag'>").append(esc(b.category())).append("</span><time>").append(date(b.posted(),"dd MMM · h:mm a")).append("</time></div><h3>").append(esc(b.title())).append("</h3><p>").append(esc(b.body())).append("</p></article>");
        return html.toString();
    }
}
