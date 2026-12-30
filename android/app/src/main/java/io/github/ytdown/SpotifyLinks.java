package io.github.ytdown;

import java.util.regex.Pattern;
import java.util.regex.Matcher;

/** Accept only Spotify's canonical public link types; no media retrieval. */
final class SpotifyLinks {
    private SpotifyLinks() {}
    private static final Pattern WEB = Pattern.compile("(?i)https://open\\.spotify\\.com/(?:intl-[a-z]{2}(?:-[a-z]{2})?/)?(track|album|playlist)/([A-Za-z0-9]{22})(?=$|[?/#\\s<>\"')\\],.])");
    private static final Pattern URI = Pattern.compile("(?i)spotify:(track|album|playlist):([A-Za-z0-9]{22})(?=$|[\\s<>\"')\\],.])");
    static String extract(String text) {
        if(text==null) return null;
        Matcher m=WEB.matcher(text);
        if(!m.find()) { m=URI.matcher(text); if(!m.find()) return null; }
        return "https://open.spotify.com/"+m.group(1).toLowerCase(java.util.Locale.ROOT)+"/"+m.group(2);
    }
    static String label(String canonical) {
        String[] parts=canonical.split("/");
        String kind=parts[3];
        return Character.toUpperCase(kind.charAt(0))+kind.substring(1)+" · "+parts[4];
    }
}
