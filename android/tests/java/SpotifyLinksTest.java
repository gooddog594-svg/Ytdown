package io.github.ytdown;

public class SpotifyLinksTest {
    static int passed=0;
    static void equal(String want,String actual) {
        if(!java.util.Objects.equals(want,actual)) throw new AssertionError("Expected "+want+" got "+actual);
        passed++;
    }
    public static void main(String[] args) {
        String id="0123456789ABCDEFGHIJKL";
        String track="https://open.spotify.com/track/"+id;
        equal(track,SpotifyLinks.extract(track+"?si=test"));
        equal(track,SpotifyLinks.extract("Listen: "+track+"\n"));
        equal(track,SpotifyLinks.extract("spotify:track:"+id));
        equal("https://open.spotify.com/album/"+id,SpotifyLinks.extract("https://open.spotify.com/intl-en/album/"+id));
        equal("https://open.spotify.com/playlist/"+id,SpotifyLinks.extract("https://open.spotify.com/playlist/"+id+"/"));
        equal(null,SpotifyLinks.extract("https://open.spotify.com.evil.example/track/"+id));
        equal(null,SpotifyLinks.extract("https://open.spotify.com/track/short"));
        equal(null,SpotifyLinks.extract("https://open.spotify.com/track/"+id+"X"));
        equal(null,SpotifyLinks.extract("https://open.spotify.com/artist/"+id));
        equal("Track · "+id,SpotifyLinks.label(track));
        System.out.println(passed+" Spotify link tests passed");
    }
}
