package io.github.ytdown;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;

final class VideoMuxer {
    interface Cancellation { void check() throws IOException; }
    private VideoMuxer() {}
    private static int track(MediaExtractor extractor, String prefix) throws IOException {
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith(prefix)) return i;
        }
        throw new IOException("Missing " + prefix + " track");
    }
    static void merge(File video, File audio, File output, Cancellation cancel) throws IOException {
        MediaExtractor v = new MediaExtractor(), a = new MediaExtractor();
        MediaMuxer muxer = null;
        boolean complete = false;
        try {
            cancel.check();
            v.setDataSource(video.getPath()); a.setDataSource(audio.getPath());
            int vi=track(v,"video/"), ai=track(a,"audio/");
            MediaFormat vf=v.getTrackFormat(vi), af=a.getTrackFormat(ai);
            if (!"video/avc".equals(vf.getString(MediaFormat.KEY_MIME)) ||
                    !"audio/mp4a-latm".equals(af.getString(MediaFormat.KEY_MIME)))
                throw new IOException("Unsupported split-stream codecs");
            v.selectTrack(vi); a.selectTrack(ai);
            muxer = new MediaMuxer(output.getPath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int vo=muxer.addTrack(vf), ao=muxer.addTrack(af);
            if (vf.containsKey(MediaFormat.KEY_ROTATION)) {
                int rotation=vf.getInteger(MediaFormat.KEY_ROTATION);
                if (rotation==0 || rotation==90 || rotation==180 || rotation==270) muxer.setOrientationHint(rotation);
            }
            muxer.start();
            long base = Math.max(0, Math.min(v.getSampleTime(),a.getSampleTime()));
            copy(v,muxer,vo,base,cancel);
            copy(a,muxer,ao,base,cancel);
            cancel.check(); muxer.stop(); complete=true;
        } catch (RuntimeException e) {
            throw new IOException("Could not combine streams: "+e.getMessage(),e);
        } finally {
            v.release(); a.release();
            try { if(muxer!=null) muxer.release(); }
            finally { if(!complete) output.delete(); }
        }
    }
    private static void copy(MediaExtractor source, MediaMuxer dest, int index, long base,
                             Cancellation cancel) throws IOException {
        ByteBuffer data=ByteBuffer.allocateDirect(1024*1024);
        MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
        int count=0;
        while(source.getSampleTrackIndex()>=0) {
            cancel.check();
            long size=source.getSampleSize();
            if(size<=0 || size>32L*1024*1024) throw new IOException("Invalid media sample size");
            if((source.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_ENCRYPTED)!=0)
                throw new IOException("Encrypted samples not supported");
            if(size>data.capacity()) data=ByteBuffer.allocateDirect((int)size);
            data.clear(); int n=source.readSampleData(data,0);
            if(n<0) break;
            int flags=(source.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC)!=0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
            info.set(0,n,Math.max(0,source.getSampleTime()-base),flags);
            data.position(0); data.limit(n);
            dest.writeSampleData(index,data,info); count++;
            if(!source.advance()) break;
        }
        if(count==0) throw new IOException("Empty media track");
    }
}
