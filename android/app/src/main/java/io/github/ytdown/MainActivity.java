package io.github.ytdown;

import android.app.Activity;
import android.content.*;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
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

public class MainActivity extends Activity {
    private EditText link;
    private Spinner quality;
    private CheckBox authorized;
    private Button start, cancel, open;
    private TextView status;
    private ProgressBar progress;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile Job active;
    private Uri lastFile;
    private final int[] heights = {360, 480, 720, 1080, 2160};
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private TextView text(String value, int size) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(Color.rgb(26,38,51));
        return t;
    }
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().setStatusBarColor(Color.rgb(19,45,61));
        getWindow().setNavigationBarColor(Color.rgb(19,45,61));
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(24),dp(40),dp(24),dp(32));
        root.setBackgroundColor(Color.rgb(245,248,250)); scroll.addView(root);
        TextView title = text("Ytdown", 32); title.setTypeface(null, android.graphics.Typeface.BOLD); root.addView(title);
        TextView subtitle = text("Save videos you have permission to download.", 16);
        subtitle.setPadding(0,dp(8),0,dp(24)); root.addView(subtitle);
        root.addView(text("Video link", 16));
        link = new EditText(this); link.setHint("Paste an HTTPS link"); link.setSingleLine(true);
        link.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        root.addView(link);
        root.addView(text("Maximum quality", 16));
        quality = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"360p","480p","720p","1080p","2160p"});
        quality.setAdapter(adapter); quality.setSelection(2); root.addView(quality);
        authorized = new CheckBox(this); authorized.setText("I own this video or have permission to download it.");
        root.addView(authorized);
        start = new Button(this); start.setText("Download"); root.addView(start);
        cancel = new Button(this); cancel.setText("Cancel"); cancel.setEnabled(false); root.addView(cancel);
        progress = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal); progress.setMax(100); root.addView(progress);
        status = text("Ready · Saves to Downloads/Ytdown", 15); status.setPadding(0,dp(12),0,dp(12)); root.addView(status);
        open = new Button(this); open.setText("Open saved video"); open.setEnabled(false); root.addView(open);
        setContentView(scroll);
        start.setOnClickListener(v -> begin());
        cancel.setOnClickListener(v -> { Job j = active; if (j != null) { j.cancelled.set(true); status.setText("Cancelling…"); cancel.setEnabled(false); } });
        open.setOnClickListener(v -> {
            if (lastFile == null) return;
            try { startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(lastFile, getContentResolver().getType(lastFile)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); }
            catch (ActivityNotFoundException e) { status.setText("No video player installed. Find the file in Downloads/Ytdown."); }
        });
        acceptShare(getIntent());
    }
    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); setIntent(intent); acceptShare(intent); }
    private void acceptShare(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction()) || active != null) return;
        String shared = intent.getStringExtra(Intent.EXTRA_TEXT);
        if (shared == null) return;
        java.util.regex.Matcher match = Pattern.compile("https://[^\\s<>]+").matcher(shared);
        if (match.find()) { link.setText(match.group()); authorized.setChecked(false); status.setText("Shared link received. Confirm permission to continue."); }
    }
    private void begin() {
        if (active != null) return;
        String url = link.getText().toString().trim();
        if (!url.startsWith("https://")) { link.setError("Enter an HTTPS video link"); return; }
        if (!authorized.isChecked()) { status.setText("Confirm you have permission first."); return; }
        Job job = new Job(); active = job;
        int height = heights[quality.getSelectedItemPosition()];
        start.setEnabled(false); cancel.setEnabled(true); link.setEnabled(false); quality.setEnabled(false); authorized.setEnabled(false);
        progress.setIndeterminate(true); status.setText("Preparing download…");
        worker.execute(() -> runDownload(job,url,height));
    }
    public final class Job {
        private final AtomicBoolean cancelled = new AtomicBoolean(false);
        public boolean isCancelled() { return cancelled.get(); }
        public void progress(int pct) {
            runOnUiThread(() -> {
                if (active != this || isDestroyed() || isCancelled()) return;
                progress.setIndeterminate(pct < 0);
                if (pct >= 0) progress.setProgress(pct);
                status.setText(pct < 0 ? "Downloading…" : "Downloading · " + pct + "%");
            });
        }
        void check() throws IOException { if (isCancelled()) throw new IOException("Cancelled"); }
    }
    private void runDownload(Job job, String url, int height) {
        File dir = null; Uri saved = null; String message;
        try {
            dir = java.nio.file.Files.createTempDirectory(getCacheDir().toPath(),"ytdown-").toFile();
            if (!Python.isStarted()) Python.start(new AndroidPlatform(getApplicationContext()));
            String path = Python.getInstance().getModule("downloader").callAttr("download",url,height,dir.getAbsolutePath(),job).toJava(String.class);
            job.check();
            File file = new File(path).getCanonicalFile();
            if (!dir.getCanonicalFile().equals(file.getParentFile())) throw new IOException("Invalid output path");
            saved = saveVideo(file,job);
            message = "Saved to Downloads/Ytdown";
        } catch (Exception e) {
            String detail = e.getMessage();
            message = job.isCancelled() ? "Cancelled" : "Download failed: " + (detail == null ? e.getClass().getSimpleName() : detail);
        } finally { if (dir != null) clean(dir); }
        Uri result = saved; String finalMessage = message;
        runOnUiThread(() -> {
            if (isDestroyed() || active != job) return;
            active = null; start.setEnabled(true); cancel.setEnabled(false); link.setEnabled(true); quality.setEnabled(true); authorized.setEnabled(true);
            progress.setIndeterminate(false); progress.setProgress(result != null ? 100 : 0); status.setText(finalMessage);
            if (result != null) { lastFile = result; open.setEnabled(true); }
        });
    }
    private Uri saveVideo(File file, Job job) throws IOException {
        ContentValues values = new ContentValues();
        String name = file.getName(); String ext = name.substring(name.lastIndexOf('.')+1).toLowerCase(java.util.Locale.ROOT);
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        values.put(MediaStore.Downloads.DISPLAY_NAME,name);
        values.put(MediaStore.Downloads.MIME_TYPE,mime == null ? "application/octet-stream" : mime);
        values.put(MediaStore.Downloads.RELATIVE_PATH,"Download/Ytdown");
        values.put(MediaStore.Downloads.IS_PENDING,1);
        ContentResolver resolver = getContentResolver();
        Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
        if (uri == null) throw new IOException("Cannot create download");
        try {
            job.progress(95);
            try (InputStream in = new FileInputStream(file); OutputStream out = resolver.openOutputStream(uri)) {
                if (out == null) throw new IOException("Cannot open download");
                byte[] buffer = new byte[65536]; int n;
                while ((n = in.read(buffer)) != -1) { job.check(); out.write(buffer,0,n); }
            }
            job.check(); values.clear(); values.put(MediaStore.Downloads.IS_PENDING,0);
            if (resolver.update(uri,values,null,null) != 1) throw new IOException("Cannot finalize download");
            return uri;
        } catch (Exception e) { resolver.delete(uri,null,null); throw new IOException("Saving failed: "+e.getMessage(),e); }
    }
    private void clean(File file) { File[] children=file.listFiles(); if(children!=null) for(File child:children) clean(child); file.delete(); }
    @Override protected void onDestroy() { Job j=active; if(j!=null) j.cancelled.set(true); worker.shutdown(); super.onDestroy(); }
}
