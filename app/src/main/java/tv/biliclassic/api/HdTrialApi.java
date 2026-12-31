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
    /** 本地播放诊断开关（默认关）：开启后才在界面显示错误码/线路摘要，不写日志不上报。 */
    public static final String KEY_DIAG = "play_diag_enabled";

    public static boolean diagEnabled() {
        return SharedPreferencesUtil.getBoolean(KEY_DIAG, false);
    }

    /** 仅本地诊断用：最近一次取流结果摘要（不写日志、不上报），供播放失败时界面提示。 */
    private static volatile String sDiag = "";
    private static volatile long sDiagAt = 0L;
    private static volatile long sCid = -1L;
    private static volatile boolean sConsumed = false;

    public static String lastDiag() {
        return sDiag;
    }

    public static long diagAt() {
        return sDiagAt;
    }

    /** 播放器首帧时调用：仅对应当前 cid、高清开关开启、10 分钟内的最近一次取流，返回一次性提示。 */
    public static String consumePlayHint(long cid) {
        try {
            if (!diagEnabled() || !isEnabled() || sConsumed) return null;
            if (cid <= 0 || cid != sCid) return null;
            if (System.currentTimeMillis() - sDiagAt > 600000L) return null;
            String d = sDiag;
            if (d == null || d.length() == 0) return null;
            sConsumed = true;
            return d;
        } catch (Throwable t) {
            return null;
        }
    }

    private static void diag(String msg) {
        sDiag = msg == null ? "" : msg;
        sDiagAt = System.currentTimeMillis();
    }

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
            sCid = playerData.cid;
            sConsumed = false;
            String accessKey = SharedPreferencesUtil.getString("access_key", "");
            if (accessKey == null || accessKey.length() == 0) {
                diag("no access_key");
                return false;
            }

            // 选流上限 cap：手动切档/分P重建时用所选 qn；首次进入跟随设置默认
            // （DASH 480P / MP4 360P），缺失时兜底 480P，避免老设备被硬拉到高规格。
            boolean exact = playerData.hdTrialExactQn && playerData.qn > 0;
            int cap;
            if (exact) {
                cap = playerData.qn;
            } else {
                cap = playerData.qn > 0
                        ? playerData.qn
                        : tv.biliclassic.SettingsActivity.getVideoQuality();
                if (cap <= 0) cap = 32;
            }
            // 网络请求档位：手动高档按所选；初始取流至少请求 1080P 以保留多档位轨道与画质列表，
            // 实际选中哪一档仍由 cap 在本地约束（请求高不等于默认播高）。
            int reqQn = exact ? cap : Math.max(cap, 80);
            byte[] reply = callGrpc(accessKey, playerData.aid, playerData.cid, reqQn, playerData.bvid);
            if (reply == null) {
                if (sDiag.length() == 0) diag("grpc no reply");
                return false;
            }
            boolean filled = fillFromReply(playerData, reply, cap);
            if (!filled && sDiag.length() == 0) diag("parse/select empty");
            return filled;
        } catch (Throwable t) {
            diag("ex " + t.getClass().getSimpleName());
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

        String lastErr = "grpc no reply";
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
                if (!response.isSuccessful() || response.body() == null) {
                    lastErr = "http " + response.code();
                    continue;
                }
                String grpcStatus = response.header("grpc-status");
                if (grpcStatus != null && !"0".equals(grpcStatus)) {
                    lastErr = "grpc " + grpcStatus;
                    continue;
                }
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
            } catch (Throwable t) {
                lastErr = "net " + t.getClass().getSimpleName();
            } finally {
                if (response != null) response.close();
            }
        }
        diag(lastErr);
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

    private static boolean fillFromReply(PlayerData playerData, byte[] reply, int reqQn) throws IOException {
        // PlayViewUniteReply.vod_info = 1
        byte[] vodInfo = firstBytesField(reply, 1);
        if (vodInfo == null) {
            diag("no vod_info");
            return false;
        }

        List<StreamEntry> streams = new ArrayList<StreamEntry>();
        int skippedDrm = 0;
        int skippedAv1 = 0;
        List<byte[]> streamMsgs = allBytesFields(vodInfo, 5);
        for (byte[] streamMsg : streamMsgs) {
            byte[] info = firstBytesField(streamMsg, 1);
            byte[] dashVideo = firstBytesField(streamMsg, 2);
            if (info == null || dashVideo == null) continue;
            long errCode = firstVarintField(info, 4, 0);
            if (errCode != 0) continue;
            // DRM 流（Widevine/BiliDRM）老内置播放器没有许可证链路，拿到也只会解码失败
            String widevinePssh = firstStringField(dashVideo, 12);
            String biliDrmUri = firstStringField(dashVideo, 13);
            if ((widevinePssh != null && widevinePssh.length() > 0)
                    || (biliDrmUri != null && biliDrmUri.length() > 0)) {
                skippedDrm++;
                continue;
            }
            StreamEntry e = new StreamEntry();
            e.quality = (int) firstVarintField(info, 1, 0);
            e.baseUrl = firstStringField(dashVideo, 1);
            e.backups = allStringFields(dashVideo, 2);
            e.codecid = (int) firstVarintField(dashVideo, 4, 0);
            // 内置 IJK 无 AV1 解码器（codecid=13），选到必然硬解/软解全失败，跳过让普通路径兜底
            if (e.codecid == 13) {
                skippedAv1++;
                continue;
            }
            if (e.quality > 0 && e.baseUrl != null && e.baseUrl.length() > 0) {
                streams.add(e);
            }
        }
        if (streams.isEmpty()) {
            diag("no playable video (drm=" + skippedDrm + " av1=" + skippedAv1 + ")");
            return false;
        }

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
        if (audioUrl.length() == 0) {
            diag("no audio");
            return false;
        }

        // 只在不超过目标档位（用户设置/手动选择）的轨道里取最高；目标缺失兜底 480P。
        int target = reqQn > 0 ? reqQn : 32;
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
        if (best == null) {
            diag("no stream <= qn" + target);
            return false;
        }

        // 候选地址：先按用户 CDN 偏好（固定镜像/标准 backup 挑选），再保留服务端原始主地址与全部 backup。
        // 固定镜像可能不接受该类特化地址签名而 403，此时在同一次取流内自动故障转移到 mCDN/其他备用，
        // 而不是直接放弃整条高清线路回退普通清晰度。
        Pick vp = pickReachable(
                PlayerApi.applyCdnTo(best.baseUrl, best.backups),
                best.baseUrl, best.backups);
        if (vp == null || vp.url == null) {
            diag("video probe " + (vp != null ? vp.lastCode : "?")
                    + " qn" + best.quality + " c" + best.codecid
                    + " " + (vp != null ? vp.lastHost : ""));
            return false;
        }
        Pick ap = pickReachable(
                PlayerApi.applyCdnTo(audioUrl, audioBackups),
                audioUrl, audioBackups);
        if (ap == null || ap.url == null) {
            diag("audio probe " + (ap != null ? ap.lastCode : "?")
                    + " " + (ap != null ? ap.lastHost : ""));
            return false;
        }
        String finalVideo = vp.url;
        String finalAudio = ap.url;
        int probe = vp.code;

        playerData.videoUrl = finalVideo;
        playerData.audioUrl = finalAudio;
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
        diag("ok qn" + best.quality + " c" + best.codecid
                + (probe == 206 || probe == 200 ? " http" + probe : "")
                + " " + hostOf(finalVideo)
                + (vp.total > 1 ? " " + vp.index + "/" + vp.total : ""));
        return true;
    }

    /** 候选探活结果；url 为 null 表示所有候选都被明确拒绝，lastCode/lastHost 记录最后一次错误。 */
    private static final class Pick {
        String url;
        int code = -1;
        int index;
        int total;
        int lastCode = -1;
        String lastHost = "";
    }

    private static void addUrl(java.util.LinkedHashSet<String> set, String u) {
        if (u != null && u.length() > 0) set.add(u);
    }

    /**
     * 在多个 CDN 候选中挑第一个可用地址：
     * 200/206 立即采用；明确 4xx/5xx 继续尝试下一个；网络异常/超时无法判定时 fail-open，
     * 保留该地址交给播放器（探活环境差异不应误杀可播流）。
     */
    private static Pick pickReachable(String preferred, String primary, List<String> backups) {
        java.util.LinkedHashSet<String> set = new java.util.LinkedHashSet<String>();
        addUrl(set, preferred);
        addUrl(set, primary);
        if (backups != null) {
            for (String b : backups) addUrl(set, b);
        }
        String[] urls = set.toArray(new String[0]);
        Pick p = new Pick();
        p.total = urls.length;
        String unknownUrl = null;
        int unknownCode = -1;
        int unknownIndex = -1;
        for (int i = 0; i < urls.length; i++) {
            int code = probeStatus(urls[i]);
            if (code == 200 || code == 206) {
                p.url = urls[i];
                p.code = code;
                p.index = i + 1;
                return p;
            }
            if (code < 0) {
                if (unknownUrl == null) {
                    unknownUrl = urls[i];
                    unknownCode = code;
                    unknownIndex = i + 1;
                }
            } else {
                p.lastCode = code;
                p.lastHost = hostOf(urls[i]);
            }
        }
        if (unknownUrl != null) {
            p.url = unknownUrl;
            p.code = unknownCode;
            p.index = unknownIndex;
            return p;
        }
        p.index = urls.length;
        return p;
    }

    /** 只在明确拿到 4xx/5xx 时返回状态码；网络异常/超时返回 -1（放行交给播放器）。 */
    private static int probeStatus(String url) {
        java.net.HttpURLConnection conn = null;
        try {
            if (url == null || url.length() == 0) return -1;
            conn = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(3000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("Range", "bytes=0-1023");
            conn.setRequestProperty("Referer", "https://www.bilibili.com/");
            conn.setRequestProperty("User-Agent", tv.biliclassic.util.NetWorkUtil.USER_AGENT_WEB);
            int code = conn.getResponseCode();
            return code;
        } catch (Throwable t) {
            return -1;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String hostOf(String url) {
        try {
            String h = new java.net.URL(url).getHost();
            return h == null ? "" : h;
        } catch (Throwable t) {
            return "";
        }
    }

    /** 播放器终态提示：仅在播放诊断开关开启时附加错误码与最近取流摘要（不写日志不上报）。 */
    public static String playerSuffix(int what, int extra) {
        try {
            if (!diagEnabled()) return "";
            String d = "";
            if (System.currentTimeMillis() - sDiagAt <= 600000L && sDiag != null) {
                d = sDiag;
            }
            if (d.length() == 0) return " [" + what + "/" + extra + "]";
            return " [" + what + "/" + extra + " " + d + "]";
        } catch (Throwable t) {
            return "";
        }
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
