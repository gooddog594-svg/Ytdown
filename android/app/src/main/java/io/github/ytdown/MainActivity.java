package io.github.ytdown;

import android.app.Activity;
import android.content.*;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.content.res.Configuration;
import android.provider.MediaStore;
import android.view.View;
import android.widget.*;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import android.webkit.MimeTypeMap;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private EditText link;
    private LinearLayout videoPanel;
    private SpotifyPanel spotifyPanel;
    private Button videoTab, spotifyTab;
    private boolean showingSpotify;
    private Spinner quality, speed;
    private Switch darkSwitch;
    private boolean dark;
    private SharedPreferences prefs;
    private CheckBox authorized;
    private Button start, cancel, open;
    private TextView status;
    private ProgressBar progress;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile Job active;
    private Uri lastFile;
    private final int[] heights = {0, 360, 480, 720, 1080, 2160};
    private final int[] limits = {0, 256*1024, 512*1024, 1024*1024, 2*1024*1024, 5*1024*1024, 10*1024*1024};
    private int selection(String key, int count) { return Math.max(0, Math.min(count - 1, prefs.getInt(key, 0))); }
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private TextView text(String value, int size) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(dark ? Color.rgb(233,239,245) : Color.rgb(26,38,51));
        return t;
    }
    @Override public void onCreate(Bundle saved) {
        prefs = getSharedPreferences("settings", MODE_PRIVATE);
        boolean systemDark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        dark = prefs.getBoolean("dark", systemDark);
        setTheme(dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(saved);
        getWindow().setStatusBarColor(Color.rgb(19,45,61));
        getWindow().setNavigationBarColor(Color.rgb(19,45,61));
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(24),dp(40),dp(24),dp(32));
        root.setBackgroundColor(dark ? Color.rgb(20,26,33) : Color.rgb(245,248,250)); scroll.addView(root);
        TextView title = text("Ytdown", 32); title.setTypeface(null, android.graphics.Typeface.BOLD); root.addView(title);
        TextView subtitle = text("Videos, Spotify links and your audio library.", 16);
        subtitle.setPadding(0,dp(8),0,dp(24)); root.addView(subtitle);
        darkSwitch = new Switch(this); darkSwitch.setText("Dark mode"); darkSwitch.setChecked(dark); root.addView(darkSwitch);
        darkSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (active != null || checked == dark) return;
            prefs.edit().putBoolean("dark",checked).apply();
            recreate();
        });
        LinearLayout tabs = new LinearLayout(this);
        videoTab = new Button(this); videoTab.setText("YouTube");
        spotifyTab = new Button(this); spotifyTab.setText("Spotify & audio");
        tabs.addView(videoTab,new LinearLayout.LayoutParams(0,dp(56),1));
        tabs.addView(spotifyTab,new LinearLayout.LayoutParams(0,dp(56),1));
        root.addView(tabs);
        videoPanel = new LinearLayout(this); videoPanel.setOrientation(LinearLayout.VERTICAL);
        root.addView(videoPanel);
        spotifyPanel = new SpotifyPanel(this,prefs,dark);
        root.addView(spotifyPanel);
        videoTab.setOnClickListener(v -> showSpotify(false));
        spotifyTab.setOnClickListener(v -> showSpotify(true));
        videoPanel.addView(text("Video link", 16));
        link = new EditText(this); link.setHint("Paste an HTTPS link"); link.setSingleLine(true);
        link.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        videoPanel.addView(link);
        videoPanel.addView(text("Preferred quality", 16));
        quality = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Auto · Best available","360p","480p","720p","1080p","2160p"});
        quality.setAdapter(adapter); quality.setSelection(selection("quality",heights.length)); videoPanel.addView(quality);
        TextView fallback = text("If the preferred quality is unavailable, use the best available.", 13); videoPanel.addView(fallback);
        videoPanel.addView(text("Download speed limit", 16));
        speed = new Spinner(this);
        speed.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Unlimited","256 KiB/s","512 KiB/s","1 MiB/s","2 MiB/s","5 MiB/s","10 MiB/s"}));
        speed.setSelection(selection("speed",limits.length)); videoPanel.addView(speed);
        authorized = new CheckBox(this); authorized.setText("I own this video or have permission to download it.");
        videoPanel.addView(authorized);
        start = new Button(this); start.setText("Download"); videoPanel.addView(start);
        cancel = new Button(this); cancel.setText("Cancel"); cancel.setEnabled(false); videoPanel.addView(cancel);
        progress = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal); progress.setMax(100); videoPanel.addView(progress);
        status = text("Ready · Saves to Movies", 15); status.setPadding(0,dp(12),0,dp(12)); videoPanel.addView(status);
        open = new Button(this); open.setText("Open saved video"); open.setEnabled(false); videoPanel.addView(open);
        setContentView(scroll);
        start.setOnClickListener(v -> begin());
        cancel.setOnClickListener(v -> { Job j = active; if (j != null) { j.cancelled.set(true); status.setText("Cancelling…"); cancel.setEnabled(false); } });
        open.setOnClickListener(v -> {
            if (lastFile == null) return;
            try { startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(lastFile, getContentResolver().getType(lastFile)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); }
            catch (ActivityNotFoundException e) { status.setText("No video player installed. Find the file in Movies."); }
        });
        showSpotify(saved != null ? saved.getBoolean("spotifyTab") : prefs.getBoolean("spotifyTab",false));
        if (saved == null) acceptShare(getIntent());
        else {
            link.setText(saved.getString("link", ""));
            spotifyPanel.restoreInput(saved.getString("spotifyInput", ""));
            authorized.setChecked(saved.getBoolean("authorized"));
            status.setText(saved.getString("status", "Ready · Saves to Movies"));
            String previous = saved.getString("lastFile");
            if (previous != null) { lastFile = Uri.parse(previous); open.setEnabled(true); }
        }
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("link", link.getText().toString());
        out.putBoolean("spotifyTab",showingSpotify);
        out.putString("spotifyInput",spotifyPanel.inputText());
        out.putBoolean("authorized", authorized.isChecked());
        out.putString("status", active == null ? status.getText().toString() : "Previous download interrupted");
        if (lastFile != null) out.putString("lastFile", lastFile.toString());
    }
    @Override protected void onPause() {
        super.onPause();
        if (prefs != null && quality != null && speed != null)
            prefs.edit().putInt("quality",quality.getSelectedItemPosition()).putInt("speed",speed.getSelectedItemPosition()).apply();
    }
    private void showSpotify(boolean show) {
        showingSpotify = show;
        videoPanel.setVisibility(show ? View.GONE : View.VISIBLE);
        spotifyPanel.setVisibility(show ? View.VISIBLE : View.GONE);
        videoTab.setEnabled(show); spotifyTab.setEnabled(!show);
        prefs.edit().putBoolean("spotifyTab",show).apply();
        if (!show) spotifyPanel.stopPlayback();
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if (requestCode == SpotifyPanel.PICK_AUDIO && resultCode == RESULT_OK && data != null) {
            showSpotify(true); spotifyPanel.importAudio(data);
        }
    }
    @Override protected void onStop() {
        if (spotifyPanel != null) spotifyPanel.stopPlayback();
        super.onStop();
    }
    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); setIntent(intent); acceptShare(intent); }
    private void acceptShare(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) return;
        String shared = intent.getStringExtra(Intent.EXTRA_TEXT);
        if (shared == null) return;
        String spotify = SpotifyLinks.extract(shared);
        if (spotify != null) { showSpotify(true); spotifyPanel.receiveLink(spotify); return; }
        if (active != null) return;
        java.util.regex.Matcher match = Pattern.compile("https://[^\\s<>]+").matcher(shared);
        if (match.find()) { showSpotify(false); link.setText(match.group()); authorized.setChecked(false); status.setText("Shared link received. Confirm permission to continue."); }
    }
    private void begin() {
        if (active != null) return;
        String url = link.getText().toString().trim();
        String spotify = SpotifyLinks.extract(url);
        if (spotify != null) { showSpotify(true); spotifyPanel.receiveLink(spotify); return; }
        if (!url.startsWith("https://")) { link.setError("Enter an HTTPS video link"); return; }
        if (!authorized.isChecked()) { status.setText("Confirm you have permission first."); return; }
        Job job = new Job(); active = job;
        int height = heights[quality.getSelectedItemPosition()];
        int rate = limits[speed.getSelectedItemPosition()];
        start.setEnabled(false); cancel.setEnabled(true); link.setEnabled(false); quality.setEnabled(false); speed.setEnabled(false); darkSwitch.setEnabled(false); authorized.setEnabled(false);
        progress.setIndeterminate(true); status.setText("Preparing download…");
        worker.execute(() -> runDownload(job,url,height,rate));
    }
    public final class Job {
        private final AtomicBoolean cancelled = new AtomicBoolean(false);
        public boolean isCancelled() { return cancelled.get(); }
        public void progress(int pct) {
            runOnUiThread(() -> {
                if (active != this || isDestroyed() || isCancelled()) return;
                progress.setIndeterminate(pct < 0);
                if (pct >= 0) progress.setProgress(pct);
                status.setText(pct < 0 ? "Downloading…" : pct == 92 ? "Combining audio and video…" : pct >= 95 ? "Saving to Movies…" : "Downloading · " + pct + "%");
            });
        }
        void check() throws IOException { if (isCancelled()) throw new IOException("Cancelled"); }
    }
    private void runDownload(Job job, String url, int height, int rate) {
        File dir = null; Uri saved = null; String message;
        try {
            dir = java.nio.file.Files.createTempDirectory(getCacheDir().toPath(),"ytdown-").toFile();
            if (!Python.isStarted()) Python.start(new AndroidPlatform(getApplicationContext()));
            String json = Python.getInstance().getModule("downloader").callAttr("download",url,height,dir.getAbsolutePath(),job,rate).toJava(String.class);
            job.check();
            JSONObject plan = new JSONObject(json);
            File file = checkedFile(dir,plan.getString("video"));
            if (plan.has("audio")) {
                File audio = checkedFile(dir,plan.getString("audio"));
                File output = checkedFile(dir,new File(dir,plan.getString("name")).getPath());
                if (output.exists()) throw new IOException("Output already exists");
                job.progress(92);
                VideoMuxer.merge(file,audio,output,job::check);
                job.check();
                file = output;
            }
            saved = saveVideo(file,job);
            message = "Saved to Movies";
        } catch (Exception e) {
            String detail = e.getMessage();
            message = job.isCancelled() ? "Cancelled" : detail != null && detail.contains("Requested format is not available") ? "No compatible video stream was returned by the source. Try another authorized video." : "Download failed: " + (detail == null ? e.getClass().getSimpleName() : detail);
        } finally { if (dir != null) clean(dir); }
        Uri result = saved; String finalMessage = message;
        runOnUiThread(() -> {
            if (isDestroyed() || active != job) return;
            active = null; start.setEnabled(true); cancel.setEnabled(false); link.setEnabled(true); quality.setEnabled(true); speed.setEnabled(true); darkSwitch.setEnabled(true); authorized.setEnabled(true);
            progress.setIndeterminate(false); progress.setProgress(result != null ? 100 : 0); status.setText(finalMessage);
            if (result != null) { lastFile = result; open.setEnabled(true); }
        });
    }
    private File checkedFile(File dir, String path) throws IOException {
        File file = new File(path).getCanonicalFile();
        if (!dir.getCanonicalFile().equals(file.getParentFile())) throw new IOException("Invalid output path");
        return file;
    }
    private Uri saveVideo(File file, Job job) throws IOException {
        ContentValues values = new ContentValues();
        String name = file.getName(); String ext = name.substring(name.lastIndexOf('.')+1).toLowerCase(java.util.Locale.ROOT);
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        if ("mkv".equals(ext)) mime = "video/x-matroska";
        if (mime == null || !mime.startsWith("video/")) throw new IOException("Unsupported video file type: "+ext);
        values.put(MediaStore.Video.Media.DISPLAY_NAME,name);
        values.put(MediaStore.Video.Media.MIME_TYPE,mime);
        values.put(MediaStore.Video.Media.RELATIVE_PATH,Environment.DIRECTORY_MOVIES + "/");
        values.put(MediaStore.Video.Media.IS_PENDING,1);
        ContentResolver resolver = getContentResolver();
        Uri uri = resolver.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),values);
        if (uri == null) throw new IOException("Cannot create download");
        try {
            job.progress(95);
            try (InputStream in = new FileInputStream(file); OutputStream out = resolver.openOutputStream(uri)) {
                if (out == null) throw new IOException("Cannot open download");
                byte[] buffer = new byte[65536]; int n;
                while ((n = in.read(buffer)) != -1) { job.check(); out.write(buffer,0,n); }
            }
            job.check(); values.clear(); values.put(MediaStore.Video.Media.IS_PENDING,0);
            if (resolver.update(uri,values,null,null) != 1) throw new IOException("Cannot finalize download");
            return uri;
        } catch (Exception e) { resolver.delete(uri,null,null); throw new IOException("Saving failed: "+e.getMessage(),e); }
    }
    private void clean(File file) { File[] children=file.listFiles(); if(children!=null) for(File child:children) clean(child); file.delete(); }
    @Override protected void onDestroy() { Job j=active; if(j!=null) j.cancelled.set(true); worker.shutdown(); if (spotifyPanel != null) spotifyPanel.stopPlayback(); super.onDestroy(); }
}
