package io.github.ytdown;

import android.app.Activity;
import android.content.*;
import android.database.Cursor;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.widget.*;
import org.json.*;
import java.util.ArrayList;

final class SpotifyPanel extends LinearLayout {
    static final int PICK_AUDIO=617;
    private final Activity host;
    private final SharedPreferences prefs;
    private final boolean dark;
    private final EditText input;
    private final TextView feedback, audioStatus;
    private final Spinner saved, audio;
    private final Button openSaved, removeSaved, play, stop, removeAudio;
    private final ArrayList<String> links=new ArrayList<>();
    private final ArrayList<String> audioUris=new ArrayList<>(), audioNames=new ArrayList<>();
    private MediaPlayer player;
    private String playingUri;
    private boolean ready;
    SpotifyPanel(Activity host,SharedPreferences prefs,boolean dark) {
        super(host); this.host=host; this.prefs=prefs; this.dark=dark;
        setOrientation(VERTICAL);
        addView(heading("Spotify"));
        addView(label("Save tracks, albums and playlists as links. Spotify handles streaming and offline listening."));
        input=new EditText(host); input.setHint("Paste a Spotify link"); input.setSingleLine(true);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        addView(input);
        Button open=button("Open in Spotify"); addView(open); open.setOnClickListener(v -> openLink(SpotifyLinks.extract(inputText())));
        Button save=button("Save link to library"); addView(save); save.setOnClickListener(v -> saveLink());
        feedback=label(""); addView(feedback);
        addView(heading("Saved Spotify links"));
        saved=new Spinner(host); addView(saved);
        openSaved=button("Open saved link"); addView(openSaved);
        removeSaved=button("Remove link"); addView(removeSaved);
        openSaved.setOnClickListener(v -> { int i=saved.getSelectedItemPosition(); if(i>=0&&i<links.size()) openLink(links.get(i)); });
        removeSaved.setOnClickListener(v -> {
            int i=saved.getSelectedItemPosition(); if(i>=0&&i<links.size()) { links.remove(i); persist(); refreshLinks(); feedback.setText("Link removed from library."); }
        });
        addView(heading("Your local audio"));
        addView(label("Import audio files you already have permission to use. Files stay in their original location."));
        Button pick=button("Add audio file"); addView(pick);
        pick.setOnClickListener(v -> {
            Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("audio/*").addCategory(Intent.CATEGORY_OPENABLE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            try { host.startActivityForResult(intent,PICK_AUDIO); }
            catch(ActivityNotFoundException e) { audioStatusMessage("No system file picker available."); }
        });
        audio=new Spinner(host); addView(audio);
        play=button("Play"); addView(play); play.setOnClickListener(v -> playSelected());
        stop=button("Stop"); addView(stop); stop.setOnClickListener(v -> stopPlayback());
        removeAudio=button("Remove from library"); addView(removeAudio); removeAudio.setOnClickListener(v -> removeAudio());
        audioStatus=label(""); addView(audioStatus);
        audio.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> parent,android.view.View view,int position,long id) {
                if(playingUri!=null && (position>=audioUris.size() || !playingUri.equals(audioUris.get(position)))) stopPlayback();
            }
            public void onNothingSelected(AdapterView<?> p) { stopPlayback(); }
        });
        load(); refreshLinks(); refreshAudio();
    }
    private TextView label(String value) {
        TextView t=new TextView(host); t.setText(value); t.setTextSize(15);
        t.setTextColor(dark?Color.rgb(233,239,245):Color.rgb(26,38,51)); return t;
    }
    private TextView heading(String value) {
        TextView t=label(value); t.setTextSize(20); t.setTypeface(null,android.graphics.Typeface.BOLD);
        int padding=Math.round(18*getResources().getDisplayMetrics().density); t.setPadding(0,padding,0,padding/2); return t;
    }
    private Button button(String value) { Button b=new Button(host); b.setText(value); return b; }
    String inputText() { return input.getText().toString(); }
    void restoreInput(String value) { input.setText(value); }
    void receiveLink(String canonical) { input.setText(canonical); feedback.setText("Spotify link received. Open or save it."); }
    private void openLink(String canonical) {
        if(canonical==null) { input.setError("Enter a Spotify track, album or playlist link"); return; }
        Intent intent=new Intent(Intent.ACTION_VIEW,Uri.parse(canonical)).setPackage("com.spotify.music");
        try { host.startActivity(intent); }
        catch(ActivityNotFoundException e) {
            try { host.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(canonical))); }
            catch(ActivityNotFoundException ignored) { feedback.setText("No app available to open this link."); }
        }
    }
    private void saveLink() {
        String canonical=SpotifyLinks.extract(inputText());
        if(canonical==null) { input.setError("Enter a Spotify track, album or playlist link"); return; }
        if(links.contains(canonical)) { feedback.setText("Already saved."); saved.setSelection(links.indexOf(canonical)); return; }
        links.add(canonical); persist(); refreshLinks(); saved.setSelection(links.size()-1); feedback.setText("Saved to library.");
    }
    private void load() {
        try {
            JSONArray arr=new JSONArray(prefs.getString("spotifyLinks","[]"));
            for(int i=0;i<arr.length();i++) {
                String canonical=SpotifyLinks.extract(arr.optString(i));
                if(canonical!=null&&!links.contains(canonical)) links.add(canonical);
            }
        } catch(JSONException ignored) {}
        try {
            JSONArray arr=new JSONArray(prefs.getString("localAudio","[]"));
            for(int i=0;i<arr.length();i++) {
                JSONObject entry=arr.optJSONObject(i); if(entry==null) continue;
                String uri=entry.optString("uri");
                if("content".equals(Uri.parse(uri).getScheme())&&!audioUris.contains(uri)) {
                    audioUris.add(uri); audioNames.add(entry.optString("name","Audio file"));
                }
            }
        } catch(JSONException ignored) {}
    }
    private void persist() {
        JSONArray l=new JSONArray(), a=new JSONArray();
        for(String link:links) l.put(link);
        for(int i=0;i<audioUris.size();i++) {
            JSONObject item=new JSONObject();
            try { item.put("uri",audioUris.get(i)); item.put("name",audioNames.get(i)); a.put(item); }
            catch(JSONException ignored) {}
        }
        prefs.edit().putString("spotifyLinks",l.toString()).putString("localAudio",a.toString()).apply();
    }
    private void refreshLinks() {
        ArrayList<String> labels=new ArrayList<>();
        for(String l:links) labels.add(SpotifyLinks.label(l));
        if(labels.isEmpty()) labels.add("No saved links");
        saved.setAdapter(new ArrayAdapter<>(host,android.R.layout.simple_spinner_dropdown_item,labels));
        saved.setEnabled(!links.isEmpty()); openSaved.setEnabled(!links.isEmpty()); removeSaved.setEnabled(!links.isEmpty());
    }
    private void refreshAudio() {
        ArrayList<String> names=new ArrayList<>(audioNames); if(names.isEmpty()) names.add("No audio files");
        audio.setAdapter(new ArrayAdapter<>(host,android.R.layout.simple_spinner_dropdown_item,names));
        audio.setEnabled(!audioUris.isEmpty()); play.setEnabled(!audioUris.isEmpty());
        removeAudio.setEnabled(!audioUris.isEmpty()); stop.setEnabled(player!=null);
    }
    void importAudio(Intent data) {
        Uri uri=data.getData();
        if(uri==null||!"content".equals(uri.getScheme())) { audioStatusMessage("Choose a supported audio file."); return; }
        int existing=audioUris.indexOf(uri.toString());
        if(existing>=0) { audio.setSelection(existing); audioStatusMessage("Already in your library."); return; }
        try {
            String type=host.getContentResolver().getType(uri);
            if(type!=null&&!type.startsWith("audio/")&&!type.equals("application/octet-stream")) { audioStatusMessage("Choose an audio file."); return; }
            host.getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
            String name="Audio file";
            try(Cursor c=host.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)) {
                if(c!=null&&c.moveToFirst()&&!c.isNull(0)) name=c.getString(0);
            } catch(RuntimeException ignored) {}
            audioUris.add(uri.toString()); audioNames.add(name); persist(); refreshAudio();
            audio.setSelection(audioUris.size()-1); audioStatusMessage("Added to your library.");
        } catch(RuntimeException e) { audioStatusMessage("Unable to keep file access. Try another document provider."); }
    }
    private void audioStatusMessage(String message) { if(audioStatus!=null) audioStatus.setText(message); }
    private void removeAudio() {
        int i=audio.getSelectedItemPosition(); if(i<0||i>=audioUris.size()) return;
        stopPlayback(); Uri uri=Uri.parse(audioUris.remove(i)); audioNames.remove(i);
        try {host.getContentResolver().releasePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}
        catch(RuntimeException ignored) {}
        persist(); refreshAudio(); audioStatusMessage("Removed from library. Original file kept.");
    }
    private void playSelected() {
        int i=audio.getSelectedItemPosition(); if(i<0||i>=audioUris.size()) return;
        String selected=audioUris.get(i);
        if(player!=null&&selected.equals(playingUri)) {
            if(!ready) return;
            try {
                if(player.isPlaying()) { player.pause(); play.setText("Resume"); audioStatusMessage("Paused"); }
                else { player.start();play.setText("Pause");audioStatusMessage("Playing "+audioNames.get(i)); }
            } catch(RuntimeException e) { stopPlayback(); audioStatusMessage("Unable to play this file."); }
            return;
        }
        stopPlayback();
        final MediaPlayer next=new MediaPlayer(); player=next; playingUri=selected; ready=false;
        try {
            next.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            next.setDataSource(host,Uri.parse(selected));
            next.setOnPreparedListener(p -> {
                if(player!=p) return;
                try { ready=true; p.start(); play.setText("Pause"); audioStatusMessage("Playing "+audioNames.get(i)); }
                catch(RuntimeException e) { stopPlayback(); audioStatusMessage("Unable to play this file."); }
            });
            next.setOnCompletionListener(p -> {if(player==p) {stopPlayback(); audioStatusMessage("Finished");}});
            next.setOnErrorListener((p,what,extra)->{if(player==p){stopPlayback();audioStatusMessage("Audio format or file access not supported.");} return true;});
            next.prepareAsync(); play.setText("Preparing…"); stop.setEnabled(true); audioStatusMessage("Opening file…");
        } catch(Exception e) { stopPlayback(); audioStatusMessage("File unavailable or unsupported. Re-import it if needed."); }
    }
    void stopPlayback() {
        MediaPlayer p=player; player=null; playingUri=null; ready=false;
        if(p!=null) { try {p.release();} catch(RuntimeException ignored) {} }
        if(play!=null) play.setText("Play");
        if(stop!=null) stop.setEnabled(false);
        if(p!=null) audioStatusMessage("Stopped");
    }
}
