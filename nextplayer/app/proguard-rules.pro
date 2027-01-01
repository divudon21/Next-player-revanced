-dontwarn org.xmlpull.v1.**
-dontnote org.xmlpull.v1.**

-keep class com.hierynomus.smbj.auth.SpnegoAuthenticator$Factory { <init>(); }

-keepclassmembers class com.hierynomus.** {
    @net.engio.mbassy.listener.Handler <methods>;
}

-keep class org.bouncycastle.jcajce.provider.** { public <init>(...); }
-keep class org.bouncycastle.jce.provider.** { public <init>(...); }

-keepclassmembers,allowobfuscation class net.engio.mbassy.dispatch.ReflectiveHandlerInvocation {
    public <init>(net.engio.mbassy.subscription.SubscriptionContext);
}

-dontwarn javax.el.**
-dontwarn org.bouncycastle.jsse.**
-dontwarn org.conscrypt.**
-dontwarn org.ietf.jgss.**
-dontwarn org.openjsse.**
-dontwarn java.rmi.UnmarshalException

-keep class dev.anilbeesetti.nextplayer.feature.player.hdr.HdrShellService { *; }

# Defensive JNI keeps for nextlib FFmpeg extraction, decoding, and probing under R8 full mode.
-keepclasseswithmembernames class io.github.anilbeesetti.nextlib.** {
    native <methods>;
}
-keep class androidx.media3.decoder.VideoDecoderOutputBuffer { *; }
-keep class io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegVideoDecoderOutputBuffer {
    private void initFromFfmpeg(long, int, boolean, boolean);
}
-keep,includedescriptorclasses class io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegAudioDecoder {
    private java.nio.ByteBuffer growOutputBuffer(androidx.media3.decoder.SimpleDecoderOutputBuffer, int);
}
-keepclassmembers class io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegProgressiveMediaExtractor {
    private int readInput(byte[], int);
    private long seekInput(long);
    private void onSample(int, long, long, int, byte[], byte[]);
    private void onTrack(int, java.lang.String, int, int, int, int, int, int, int, int, int, int, byte[], java.lang.String);
    private void onTrackMeta(int, byte[], int);
    private void onChapter(byte[], long, long);
    private void onVideoFormat(int, int, float, int, int, int, int, int, byte[]);
    private void onTracksEnded(long, boolean);
    private void onFont(byte[]);
}
-keep class io.github.anilbeesetti.nextlib.mediainfo.MediaInfoBuilder {
    private void onError();
    private void onMediaInfoFound(java.lang.String, long);
    private void onVideoStreamFound(int, java.lang.String, java.lang.String, java.lang.String, int, long, double, int, int, int, long);
    private void onAudioStreamFound(int, java.lang.String, java.lang.String, java.lang.String, int, long, java.lang.String, int, int, java.lang.String);
    private void onSubtitleStreamFound(int, java.lang.String, java.lang.String, java.lang.String, int);
    private void onChapterFound(int, java.lang.String, long, long);
}

# NewPipeExtractor + Rhino JS deobfuscation + nanojson + jsoup + protobuf-javalite under R8 full mode.
-keep class org.schabi.newpipe.extractor.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class com.grack.nanojson.** { *; }
-keep class org.jsoup.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn org.mozilla.javascript.**
-dontwarn org.mozilla.classfile.**
-dontwarn javax.annotation.**
-dontwarn javax.naming.**
-dontwarn java.beans.**
-dontwarn java.awt.**
-dontwarn javax.swing.**

