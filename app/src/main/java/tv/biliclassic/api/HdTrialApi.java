package tv.biliclassic.api;

import android.os.Build;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

import tv.biliclassic.model.PlayerData;
import tv.biliclassic.util.SdkHelper;
import tv.biliclassic.util.SharedPreferencesUtil;

/**
 * 高清试看（隐藏功能）：走 App 端 gRPC PlayViewUnite，VideoVod.is_need_trial=true。
 * 仅现代设备（API 21+）且短信登录拿到 access_key 时可用；失败静默回退普通 Web 取流。
 * protobuf 手写编解码，只处理需要的字段；不做计时与上报，失败静默回退。
 */
public final class HdTrialApi {

    public static final String KEY_UNLOCKED = "hd_trial_unlocked";
    public static final String KEY_ENABLED = "hd_trial_enabled";

    private static final String[] GRPC_URLS = {
            "https://app.bilibili.com/bilibili.app.playerunite.v1.Player/PlayViewUnite",
            "https://grpc.biliapi.net/bilibili.app.playerunite.v1.Player/PlayViewUnite"
    };

    private HdTrialApi() {
    }

    public static boolean isUnlocked() {
        return SharedPreferencesUtil.getBoolean(KEY_UNLOCKED, false);
    }

    public static boolean isEnabled() {
        return isUnlocked()
                && SharedPreferencesUtil.getBoolean(KEY_ENABLED, false)
                && SdkHelper.getSdkInt() >= 21;
    }

    /** 成功填好 playerData 返回 true；任何失败返回 false 走普通路径。 */
    public static boolean tryFill(PlayerData playerData) {
        try {
            if (!isEnabled() || playerData == null || playerData.aid <= 0
                    || playerData.cid <= 0) {
                return false;
            }
            String accessKey = SharedPreferencesUtil.getString("access_key", "");
            if (accessKey == null || accessKey.length() == 0) return false;

            int reqQn = playerData.hdTrialExactQn && playerData.qn > 0
                    ? playerData.qn : 120;
            byte[] reply = callGrpc(accessKey, playerData.aid, playerData.cid, reqQn, playerData.bvid);
            if (reply == null) return false;
            return fillFromReply(playerData, reply);
        } catch (Throwable t) {
            return false;
        }
    }

    // ---------- gRPC ----------

    private static byte[] callGrpc(String accessKey, long aid, long cid, int reqQn, String bvid)
            throws IOException {
        // VideoVod: aid=1 cid=2 qn=3 fnver=4 fnval=5 download=6 force_host=7 fourk=8
        //           prefer_codec_type=9 voice_balance=10 is_need_trial=11
        ByteArrayOutputStream vod = new ByteArrayOutputStream();
        writeVarintField(vod, 1, aid);
        writeVarintField(vod, 2, cid);
        writeVarintField(vod, 3, reqQn);
        writeVarintField(vod, 4, 0);
        writeVarintField(vod, 5, 4048);
        writeVarintField(vod, 6, 0);
        writeVarintField(vod, 7, 1);
        writeVarintField(vod, 8, 1);
        int codec = tv.biliclassic.SettingsActivity.getDashCodec() == 1 ? 2 : 1;
        writeVarintField(vod, 9, codec);
        writeVarintField(vod, 10, 1);
        writeVarintField(vod, 11, 1);

        ByteArrayOutputStream req = new ByteArrayOutputStream();
        writeBytesField(req, 1, vod.toByteArray());
        writeStringField(req, 2, "united.player-video-detail.0.0");
        writeStringField(req, 3, "default-value");
        writeBytesField(req, 4, mapEntry("short_edge", "1080"));
        writeBytesField(req, 4, mapEntry("long_edge", "1920"));
        if (bvid != null && bvid.length() > 0) {
            writeStringField(req, 5, bvid);
        }
        writeStringField(req, 8, "normal");
        writeVarintField(req, 9, 0);
        byte[] payload = req.toByteArray();

        // gRPC 帧: 1 字节压缩标志 + 4 字节大端长度
        byte[] frame = new byte[payload.length + 5];
        frame[0] = 0;
        frame[1] = (byte) ((payload.length >>> 24) & 0xff);
        frame[2] = (byte) ((payload.length >>> 16) & 0xff);
        frame[3] = (byte) ((payload.length >>> 8) & 0xff);
        frame[4] = (byte) (payload.length & 0xff);
        System.arraycopy(payload, 0, frame, 5, payload.length);

        String buvid = LoginApi.buvid();
        String metaBin = metadataBin(accessKey, buvid);
        String networkBin = networkBin();
        String ua = buildUserAgent();

        OkHttpClient client = new OkHttpClient.Builder()
                .protocols(Collections.singletonList(Protocol.HTTP_1_1))
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .build();

        for (int i = 0; i < GRPC_URLS.length; i++) {
            Request request = new Request.Builder()
                    .url(GRPC_URLS[i])
                    .post(RequestBody.create(
                            MediaType.parse("application/grpc"), frame))
                    .header("content-type", "application/grpc")
                    .header("app-key", "android64")
                    .header("authorization", "identify_v1 " + accessKey)
                    .header("buvid", buvid)
                    .header("x-bili-metadata-bin", metaBin)
                    .header("x-bili-network-bin", networkBin)
                    .header("user-agent", ua)
                    .build();
            Response response = null;
            try {
                response = client.newCall(request).execute();
                if (!response.isSuccessful() || response.body() == null) continue;
                String grpcStatus = response.header("grpc-status");
                if (grpcStatus != null && !"0".equals(grpcStatus)) continue;
                String encoding = response.header("grpc-encoding");
                byte[] body = response.body().bytes();
                if (body.length < 5) continue;
                int flag = body[0] & 0xff;
                if (flag == 0x80) continue;
                if (flag != 0) {
                    if ("gzip".equals(encoding)) {
                        body = gunzip(java.util.Arrays.copyOfRange(body, 5, body.length));
                    } else {
                        continue;
                    }
                    if (body == null || body.length == 0) continue;
                    return body;
                }
                int len = ((body[1] & 0xff) << 24) | ((body[2] & 0xff) << 16)
                        | ((body[3] & 0xff) << 8) | (body[4] & 0xff);
                if (len <= 0 || 5 + len > body.length) continue;
                byte[] out = new byte[len];
                System.arraycopy(body, 5, out, 0, len);
                return out;
            } catch (Throwable ignored) {
                // silent fallback
            } finally {
                if (response != null) response.close();
            }
        }
        return null;
    }

    private static byte[] gunzip(byte[] data) throws IOException {
        java.io.ByteArrayInputStream in = new java.io.ByteArrayInputStream(data);
        java.util.zip.GZIPInputStream gz = new java.util.zip.GZIPInputStream(in);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        try {
            while ((n = gz.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
        } finally {
            try { gz.close(); } catch (Exception ignored) {}
        }
        return out.toByteArray();
    }

    private static byte[] mapEntry(String key, String value) throws IOException {
        ByteArrayOutputStream e = new ByteArrayOutputStream();
        writeStringField(e, 1, key);
        writeStringField(e, 2, value);
        return e.toByteArray();
    }

    private static String networkBin() throws IOException {
        // Network: type=1 (WIFI=1) tf=2 oid=3；声明 Wi-Fi 让服务端按 Wi-Fi 环境评估下发
        ByteArrayOutputStream n = new ByteArrayOutputStream();
        writeVarintField(n, 1, 1);
        return Base64.encodeToString(n.toByteArray(),
                Base64.NO_WRAP | Base64.NO_PADDING);
    }

    private static String buildUserAgent() {
        String model = Build.MODEL != null ? Build.MODEL.replace(' ', '_') : "android";
        String osVer = Build.VERSION.RELEASE != null ? Build.VERSION.RELEASE : "10";
        return "Dalvik/2.1.0 (Linux; U; Android " + osVer + "; " + model + ") "
                + "8.62.0 os/android model/" + model
                + " mobi_app/android build/8620300 channel/master innerVer/8620300 osVer/"
                + osVer + " network/2";
    }

    private static String metadataBin(String accessKey, String buvid) throws IOException {
        // Metadata: access_key=1 mobi_app=2 device=3(留空) build=4 channel=5 buvid=6 platform=7
        ByteArrayOutputStream m = new ByteArrayOutputStream();
        writeStringField(m, 1, accessKey);
        writeStringField(m, 2, "android");
        writeVarintField(m, 4, 8620300);
        writeStringField(m, 5, "master");
        writeStringField(m, 6, buvid);
        writeStringField(m, 7, "android");
        return Base64.encodeToString(m.toByteArray(), Base64.NO_WRAP | Base64.NO_PADDING);
    }

    // ---------- 回包解析 ----------

    private static class StreamEntry {
        int quality;
        int codecid;
        String baseUrl;
        List<String> backups = new ArrayList<String>();
    }

    private static boolean fillFromReply(PlayerData playerData, byte[] reply) throws IOException {
        // PlayViewUniteReply.vod_info = 1
        byte[] vodInfo = firstBytesField(reply, 1);
        if (vodInfo == null) return false;

        List<StreamEntry> streams = new ArrayList<StreamEntry>();
        List<byte[]> streamMsgs = allBytesFields(vodInfo, 5);
        for (byte[] streamMsg : streamMsgs) {
            byte[] info = firstBytesField(streamMsg, 1);
            byte[] dashVideo = firstBytesField(streamMsg, 2);
            if (info == null || dashVideo == null) continue;
            long errCode = firstVarintField(info, 4, 0);
            if (errCode != 0) continue;
            StreamEntry e = new StreamEntry();
            e.quality = (int) firstVarintField(info, 1, 0);
            e.baseUrl = firstStringField(dashVideo, 1);
            e.backups = allStringFields(dashVideo, 2);
            e.codecid = (int) firstVarintField(dashVideo, 4, 0);
            if (e.quality > 0 && e.baseUrl != null && e.baseUrl.length() > 0) {
                streams.add(e);
            }
        }
        if (streams.isEmpty()) return false;

        // 音频: VodInfo.dash_audio = 6, DashItem id=1 base_url=2 backup_url=3 bandwidth=4
        String audioUrl = "";
        List<String> audioBackups = new ArrayList<String>();
        long bestBandwidth = -1;
        for (byte[] audioMsg : allBytesFields(vodInfo, 6)) {
            long id = firstVarintField(audioMsg, 1, 0);
            if (id == 30250 || id == 30251) continue; // 杜比/HiRes 跳过
            String url = firstStringField(audioMsg, 2);
            long bandwidth = firstVarintField(audioMsg, 4, 0);
            if (url != null && url.length() > 0 && bandwidth > bestBandwidth) {
                bestBandwidth = bandwidth;
                audioUrl = url;
                audioBackups = allStringFields(audioMsg, 3);
            }
        }
        if (audioUrl.length() == 0) return false;

        // 手动切画质/切分P按指定档位取（含 720P/1080P 等 <=80 的档）；初始默认挑不高于 4K 的最高档
        int target = playerData.hdTrialExactQn && playerData.qn > 0
                ? playerData.qn : 120;
        boolean preferHevc = tv.biliclassic.SettingsActivity.getDashCodec() == 1;
        StreamEntry best = null;
        for (StreamEntry e : streams) {
            if (e.quality > target) continue;
            if (best == null || e.quality > best.quality
                    || (e.quality == best.quality
                    && codecRank(e.codecid, preferHevc) < codecRank(best.codecid, preferHevc))) {
                best = e;
            }
        }
        if (best == null) {
            for (StreamEntry e : streams) {
                if (best == null || e.quality < best.quality) best = e;
            }
        }
        if (best == null) return false;

        playerData.videoUrl = PlayerApi.applyCdnTo(best.baseUrl, best.backups);
        playerData.audioUrl = PlayerApi.applyCdnTo(audioUrl, audioBackups);
        playerData.qn = best.quality;
        long timelength = firstVarintField(vodInfo, 3, 0);
        if (timelength > 0) playerData.durationMs = timelength;
        playerData.danmakuUrl = "https://comment.bilibili.com/" + playerData.cid + ".xml";
        playerData.timeStamp = System.currentTimeMillis();

        // 画质列表
        List<Integer> qualities = new ArrayList<Integer>();
        for (StreamEntry e : streams) {
            if (!qualities.contains(e.quality)) qualities.add(e.quality);
        }
        Collections.sort(qualities, new Comparator<Integer>() {
            public int compare(Integer a, Integer b) {
                return b - a;
            }
        });
        String[] names = new String[qualities.size()];
        int[] values = new int[qualities.size()];
        for (int i = 0; i < qualities.size(); i++) {
            values[i] = qualities.get(i);
            names[i] = qualityLabel(values[i]);
        }
        playerData.qnStrList = names;
        playerData.qnValueList = values;
        return true;
    }

    private static int codecRank(int codecid, boolean preferHevc) {
        // 7=AVC 12=HEVC 13=AV1
        if (preferHevc) {
            if (codecid == 12) return 0;
            if (codecid == 7) return 1;
            return 2;
        }
        if (codecid == 7) return 0;
        if (codecid == 12) return 1;
        return 2;
    }

    private static String qualityLabel(int qn) {
        switch (qn) {
            case 127: return "8K";
            case 126: return "杜比视界";
            case 125: return "HDR";
            case 120: return "4K";
            case 116: return "1080P60";
            case 112: return "1080P+";
            case 80: return "1080P";
            case 74: return "720P60";
            case 64: return "720P";
            case 32: return "480P";
            case 16: return "360P";
            default: return String.valueOf(qn);
        }
    }

    // ---------- protobuf wire ----------

    private static void writeVarint(ByteArrayOutputStream out, long value) {
        while (true) {
            if ((value & ~0x7fL) == 0) {
                out.write((int) value);
                return;
            }
            out.write(((int) value & 0x7f) | 0x80);
            value >>>= 7;
        }
    }

    private static void writeVarintField(ByteArrayOutputStream out, int field, long value)
            throws IOException {
        writeVarint(out, ((long) field << 3));
        writeVarint(out, value);
    }

    private static void writeBytesField(ByteArrayOutputStream out, int field, byte[] data)
            throws IOException {
        writeVarint(out, ((long) field << 3) | 2);
        writeVarint(out, data.length);
        out.write(data);
    }

    private static void writeStringField(ByteArrayOutputStream out, int field, String s)
            throws IOException {
        writeBytesField(out, field, s.getBytes("UTF-8"));
    }

    private static class Reader {
        final byte[] data;
        int pos;

        Reader(byte[] data) {
            this.data = data;
        }

        long readVarint() throws IOException {
            long result = 0;
            int shift = 0;
            while (pos < data.length) {
                int b = data[pos++] & 0xff;
                result |= ((long) (b & 0x7f)) << shift;
                if ((b & 0x80) == 0) return result;
                shift += 7;
                if (shift > 63) throw new IOException("varint too long");
            }
            throw new IOException("truncated varint");
        }

        byte[] readBytes() throws IOException {
            int len = (int) readVarint();
            if (len < 0 || pos + len > data.length) throw new IOException("bad length");
            byte[] out = new byte[len];
            System.arraycopy(data, pos, out, 0, len);
            pos += len;
            return out;
        }

        void skip(int wireType) throws IOException {
            switch (wireType) {
                case 0:
                    readVarint();
                    break;
                case 1:
                    pos += 8;
                    break;
                case 2:
                    readBytes();
                    break;
                case 5:
                    pos += 4;
                    break;
                default:
                    throw new IOException("bad wire type " + wireType);
            }
            if (pos > data.length) throw new IOException("truncated");
        }
    }

    private static List<byte[]> allBytesFields(byte[] msg, int field) throws IOException {
        List<byte[]> out = new ArrayList<byte[]>();
        Reader r = new Reader(msg);
        while (r.pos < msg.length) {
            long tag = r.readVarint();
            int f = (int) (tag >>> 3);
            int wire = (int) (tag & 7);
            if (f == field && wire == 2) {
                out.add(r.readBytes());
            } else {
                r.skip(wire);
            }
        }
        return out;
    }

    private static byte[] firstBytesField(byte[] msg, int field) throws IOException {
        List<byte[]> all = allBytesFields(msg, field);
        return all.isEmpty() ? null : all.get(0);
    }

    private static List<String> allStringFields(byte[] msg, int field) throws IOException {
        List<String> out = new ArrayList<String>();
        for (byte[] b : allBytesFields(msg, field)) {
            out.add(new String(b, "UTF-8"));
        }
        return out;
    }

    private static String firstStringField(byte[] msg, int field) throws IOException {
        List<String> all = allStringFields(msg, field);
        return all.isEmpty() ? null : all.get(0);
    }

    private static long firstVarintField(byte[] msg, int field, long def) throws IOException {
        Reader r = new Reader(msg);
        while (r.pos < msg.length) {
            long tag = r.readVarint();
            int f = (int) (tag >>> 3);
            int wire = (int) (tag & 7);
            if (f == field && wire == 0) {
                return r.readVarint();
            }
            r.skip(wire);
        }
        return def;
    }
}
