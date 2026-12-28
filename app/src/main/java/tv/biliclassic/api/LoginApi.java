package tv.biliclassic.api;

import android.content.Context;
import android.graphics.Bitmap;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import org.json.JSONArray;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.util.Locale;


import tv.biliclassic.util.DeviceUtils;
import tv.biliclassic.util.NetWorkUtil;
import tv.biliclassic.util.SharedPreferencesUtil;
import tv.biliclassic.util.QRCodeUtil;

/*
 * 本登录API基于以下项目修改，致谢前辈：
 *   - 哔哩终端 (BiliTerminal) by RobinNotBad
 *   - 腕上哔哩 (WristBilibili) by luern0313
 *   - PiliPlus by bggRGjQaUbCoE
 *
 * 本程序是自由软件，遵循 GNU 通用公共许可证第 3 版（或更高版本）发布。
 * 你可以重新分发或修改它，希望它能为你带来快乐。
 *
 * 详情请参阅 GNU 通用公共许可证：
 * <https://www.gnu.org/licenses/>
 *
 * 修改者：一只毛子球 (BiliClassic)
 * 修改时间：2026年10月7日
 *
 * 安卓1也要看B站！
 */
public class LoginApi {

    private static String oauthKey = "";
    // 当前线程最近一次 postForm 响应收集到的 Set-Cookie 键值对（仅本次请求，不混入本地旧 Cookie）
    private static final ThreadLocal<String> sLastSetCookiePairs = new ThreadLocal<String>();
    private static final ThreadLocal<Integer> sLastHttpStatus = new ThreadLocal<Integer>();
    private static volatile String sCachedWebKey = "";
    private static volatile long sCachedWebKeyAt = 0L;

    /**
     * 获取登录二维码
     * @param context 上下文（用于计算二维码尺寸）
     * @return 二维码 Bitmap
     */
    public static Bitmap getLoginQR(Context context) throws JSONException, IOException {
        String url = "https://passport.bilibili.com/x/passport-login/web/qrcode/generate?source=main-fe-header&go_url=https:%2F%2Fwww.bilibili.com%2F";

        String response = NetWorkUtil.get(url);
        if (response == null || response.length() == 0) {
            throw new IOException("获取二维码失败：网络返回为空");
        }

        JSONObject json = new JSONObject(response);
        JSONObject data = json.getJSONObject("data");
        oauthKey = data.getString("qrcode_key");
        String qrUrl = data.getString("url");
        // 二维码尺寸按屏幕自适应：min(屏幕宽 - 左右留白, 260dp)，并保证不小于 120dp
        int qrSizePx = computeQrSize(context);
        return QRCodeUtil.createQRCodeBitmap(context, qrUrl, qrSizePx, qrSizePx);
    }

    /**
     * 按屏幕宽度自适应二维码像素尺寸。
     * 屏幕宽 - 左右留白（32dp），上限取 260dp 与屏幕宽 70% 的较小值，避免小屏超屏。
     */
    private static int computeQrSize(android.content.Context context) {
        try {
            android.util.DisplayMetrics dm = context.getResources().getDisplayMetrics();
            float density = dm.density;
            int screenW = dm.widthPixels;
            int marginPx = (int) (32 * density + 0.5f);
            int maxPx = (int) (260 * density + 0.5f);
            int maxRatioPx = (int) (screenW * 0.7f);
            int size = screenW - marginPx;
            if (size > maxPx) {
                size = maxPx;
            }
            if (size > maxRatioPx) {
                size = maxRatioPx;
            }
            if (size < (int) (120 * density + 0.5f)) {
                size = (int) (120 * density + 0.5f);
            }
            return size;
        } catch (Throwable t) {
            return 320;
        }
    }

    /**
     * 获取登录状态
     * @return 响应字符串
     */
    public static String getLoginState() throws IOException {
        if (oauthKey == null || oauthKey.length() == 0) {
            throw new IOException("oauthKey 为空，请先调用 getLoginQR()");
        }
        String url = "https://passport.bilibili.com/x/passport-login/web/qrcode/poll?source=main-fe-header&qrcode_key=" + oauthKey;
        return NetWorkUtil.get(url);
    }

    /**
     * 解析登录状态响应
     * poll 接口结构：外层 code 恒为 0（请求成功），
     * 扫码状态在 data.code：86101 未扫描 / 86090 已扫描待确认 / 86038 已过期 / 0 登录成功
     *
     * @param response 轮询返回的字符串
     * @return 0: 未扫描, 1: 已扫描等待确认, 2: 登录成功, -1: 已过期, -2: 错误
     */
    public static int parseLoginState(String response) {
        if (response == null || response.length() == 0) {
            return -2;
        }
        try {
            JSONObject json = new JSONObject(response);
            int code = json.optInt("code", -1);
            if (code != 0) {
                // 请求本身失败（网络/参数问题），不是扫码状态
                return -2;
            }
            JSONObject data = json.optJSONObject("data");
            if (data == null) {
                return -2;
            }
            int scanCode = data.optInt("code", -1);
            if (scanCode == 0) {
                return 2;
            } else if (scanCode == 86101) {
                return 0;
            } else if (scanCode == 86090) {
                return 1;
            } else if (scanCode == 86038) {
                return -1;
            } else {
                return -2;
            }
        } catch (JSONException e) {
            return -2;
        }
    }

    /**
     * 保存登录信息
     */
    public static void saveLoginInfo(String response) {
        if (response == null || response.length() == 0) return;
        try {
            JSONObject json = new JSONObject(response);
            JSONObject data = json.getJSONObject("data");

            if (data.has("mid")) {
                SharedPreferencesUtil.putLong(SharedPreferencesUtil.mid, data.getLong("mid"));
            }
            if (data.has("csrf")) {
                SharedPreferencesUtil.putString(SharedPreferencesUtil.csrf, data.getString("csrf"));
            }
        } catch (JSONException e) {
            e.printStackTrace();
        }
    }

    /**
     * 请求 SSO 登录
     */
    public static void requestSSOs() throws JSONException, IOException {
        String listUrl = "https://passport.bilibili.com/x/passport-login/web/sso/list";
        String csrf = NetWorkUtil.getCsrf();

        NetWorkUtil.FormData formData = new NetWorkUtil.FormData();
        formData.put("csrf", csrf);

        String response = NetWorkUtil.post(listUrl, formData.toString());
        if (response == null || response.length() == 0) {
            return;
        }

        JSONObject listResult = new JSONObject(response);
        if (listResult.has("data") && !listResult.isNull("data")) {
            JSONObject data = listResult.getJSONObject("data");
            if (data.has("sso") && !data.isNull("sso")) {
                org.json.JSONArray sso = data.getJSONArray("sso");
                for (int i = 0; i < sso.length(); i++) {
                    String ssoUrl = sso.getString(i);
                    if (ssoUrl != null && ssoUrl.length() > 0) {
                        try {
                            NetWorkUtil.post(ssoUrl, "");
                        } catch (IOException e) {
                            // 忽略单个 SSO 失败
                        }
                    }
                }
            }
        }
    }

    public static final String APP_KEY = "dfca71928277209b";
    public static final String APP_SEC = "b5475a8825547a4fc26c7d518eaaa02e";
    public static final String APP_UA =
            "Mozilla/5.0 BiliDroid/2.0.1 (bbcallen@gmail.com) os/android model/android_hd"
                    + " mobi_app/android_hd build/2001100 channel/master innerVer/2001100 osVer/15 network/2";
    public static final String STATISTICS = "{\"appId\":5,\"platform\":3,\"version\":\"2.0.1\",\"abtest\":\"\"}";

    // 短信登录专用 profile（对齐官方粉版 8.91.1 账号槽位 1 画像，密钥经 libbili.so 原生核对）。
    // appkey=783b... / secret=2653... 为粉版 mobi_app=android 账号登录默认槽位 1 密钥，
    // build / channel / UA / locale 必须与之同属粉版官方直链身份，避免跨包跨渠道混用。
    private static final String SMS_APP_KEY = "783bbb7264451d82";
    private static final String SMS_APP_SEC = "2653583c8873dea268ab9386918b1d65";
    private static final String SMS_MOBI_APP = "android";
    private static final String SMS_BUILD = "8911100";
    private static final String SMS_CHANNEL = "bili";
    private static final String SMS_UA = "Mozilla/5.0 BiliDroid/8.91.1 (bbcallen@gmail.com)";
    private static final String SMS_STATISTICS = "{\"appId\":1,\"platform\":3,\"version\":\"8.91.1\",\"abtest\":\"\"}";

    private static final String URL_SMS_SEND = "https://passport.bilibili.com/x/passport-login/sms/send";
    private static final String URL_SMS_LOGIN = "https://passport.bilibili.com/x/passport-login/login/sms";
    private static final String URL_PRE_CAPTCHA = "https://passport.bilibili.com/x/safecenter/captcha/pre";
    private static final String URL_WEB_KEY = "https://passport.bilibili.com/x/passport-login/web/key";

    // 对外结果

    /** 发送验证码结果 */
    public static class SendResult {
        public boolean ok = false;
        public int code = -1;
        public String message = "";
        public String captchaKey = "";
        /** 本次发码会话标识，登录提交验证码时需原样带回 */
        public String loginSessionId = "";
        /** 是否需要人机验证（含 -105 / code=0 带 recaptcha_url / 86214 / 2400） */
        public boolean needGeetest = false;
        /** code=1003：验证码此前已发送（60s CD 内），应提示查收而不是当作失败重发 */
        public boolean alreadySent = false;
        /** code=86104：手机号短信通道被风控，禁止继续重试 */
        public boolean riskBlocked = false;
        /** HTTP 412 / WAF 级风控拦截（非手机号专属 86104），需立即停止重试 */
        public boolean wafBlocked = false;
        /** 人机验证地址（含 gee_gt / gee_challenge / recaptcha_token） */
        public String recaptchaUrl = "";
        public String geeGt = "";
        public String geeChallenge = "";
        public String recaptchaToken = "";

        public boolean hasGee() {
            return geeGt != null && geeGt.length() > 0
                    && geeChallenge != null && geeChallenge.length() > 0;
        }
    }

    /** 验证码登录结果 */
    public static class LoginResult {
        public boolean ok = false;
        public int code = -1;
        public String message = "";
        public String cookieString = "";
        /** 需要内嵌 WebView 打开官方 H5 页面完成二次风控验证 */
        public boolean needVerify = false;
        public String verifyUrl = "";
        /** 命中 HTTP 412 等硬风控，必须停止自动重试 */
        public boolean riskStopped = false;
    }

    // 发送短信验证码

    /** 生成 32 位无连字符登录会话标识（官方要求发码与登录保持一致） */
    public static String newLoginSessionId() {
        return md5Hex(buvid() + System.currentTimeMillis() + randomString(8));
    }

    /**
     * 发送短信验证码。
     * 第一步 gee 参数留空直发（信任分够时直接发码，无需滑块）；被要求人机验证时传入滑块结果与同一 sessionId 重发。
     */
    public static SendResult sendSms(String tel, String cid, String loginSessionId,
                                     String geeChallenge, String geeValidate,
                                     String geeSeccode, String recaptchaToken) {
        SendResult r = new SendResult();
        try {
            long tsMs = System.currentTimeMillis();
            LinkedHashMap<String, String> p = smsBaseParams(tsMs / 1000);
            p.put("cid", areaCode(cid));
            p.put("tel", tel);
            String session = (loginSessionId == null || loginSessionId.length() == 0)
                    ? newLoginSessionId() : loginSessionId;
            p.put("login_session_id", session);
            r.loginSessionId = session;

            if (geeChallenge != null && geeChallenge.length() > 0) {
                p.put("gee_challenge", geeChallenge);
            }
            if (geeSeccode != null && geeSeccode.length() > 0) {
                p.put("gee_seccode", geeSeccode);
            }
            if (geeValidate != null && geeValidate.length() > 0) {
                p.put("gee_validate", geeValidate);
            }
            if (recaptchaToken != null && recaptchaToken.length() > 0) {
                p.put("recaptcha_token", recaptchaToken);
            }

            // 登录前不携带本地旧账号 Cookie，避免把新登录请求绑到旧账号会话上
            JSONObject j = postForm(URL_SMS_SEND, appSign(p, SMS_APP_KEY, SMS_APP_SEC),
                    smsHeaders(), false);
            r.code = j.optInt("code", -1);
            r.message = j.optString("message", "");
            JSONObject d = j.optJSONObject("data");
            if (d != null) {
                r.captchaKey = d.optString("captcha_key", "");
                r.recaptchaUrl = d.optString("recaptcha_url", "");
            }
            if (r.recaptchaUrl != null && r.recaptchaUrl.length() > 0) {
                fillGeeFromUrl(r, r.recaptchaUrl);
            }

            Integer httpObj = sLastHttpStatus.get();
            if ((httpObj != null && httpObj.intValue() == 412) || r.code == -412 || r.code == -352) {
                r.wafBlocked = true;
                r.riskBlocked = false;
                r.message = "触发网络风控（HTTP 412），请停止重试、换正常网络冷却 24~72 小时，或改用扫码登录";
                return r;
            }

            if (r.code == 0) {
                // 官版 sms/send 成功判据为 code==0 且 recaptcha_url 为空；
                // captcha_key 是可选备用值，无则不强求、登录时不传即可
                if (r.recaptchaUrl.length() == 0) {
                    r.ok = true;
                } else {
                    r.needGeetest = true;
                }
            } else if (r.code == -105 || r.code == 86214) {
                // -105 通用触发人机验证；86214 极验参数直接放在 data 字段
                r.needGeetest = true;
                fillGeeFromData(r, d);
            } else if (r.code == 2400) {
                // 登录秘钥(recaptcha_token)缺失或失效：需要先 preCapture
                r.needGeetest = true;
            } else if (r.code == 1003) {
                r.alreadySent = true;
            } else if (r.code == 86104) {
                r.riskBlocked = true;
            }
        } catch (Throwable e) {
            r.code = -1;
            r.message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        }
        return r;
    }

    /** SMS profile 公共参数（mobi_app=android / build=8911100 / channel=bili，buvid==local_id） */
    private static LinkedHashMap<String, String> smsBaseParams(long tsSec) {
        LinkedHashMap<String, String> p = new LinkedHashMap<String, String>();
        p.put("build", SMS_BUILD);
        p.put("buvid", buvid());
        p.put("c_locale", "zh_CN");
        p.put("channel", SMS_CHANNEL);
        p.put("disable_rcmd", "0");
        p.put("local_id", buvid());
        p.put("mobi_app", SMS_MOBI_APP);
        p.put("platform", "android");
        p.put("s_locale", "zh_CN");
        p.put("statistics", SMS_STATISTICS);
        p.put("ts", String.valueOf(tsSec));
        p.put("bili_local_id", buvid());
        p.put("device", "phone");
        p.put("device_id", deviceId());
        p.put("device_name", deviceName());
        p.put("device_platform", devicePlatform());
        return p;
    }

    /** 区号为空按 86 处理 */
    private static String areaCode(String cid) {
        if (cid == null || cid.length() == 0) {
            return "86";
        }
        return cid;
    }

    /** 从 recaptcha_url 解析 gee_gt / gee_challenge / recaptcha_token */
    private static void fillGeeFromUrl(SendResult r, String url) {
        try {
            int q = url.indexOf('?');
            if (q < 0) {
                return;
            }
            String query = url.substring(q + 1);
            for (String pair : query.split("&")) {
                int eq = pair.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                String k = pair.substring(0, eq);
                String v = java.net.URLDecoder.decode(pair.substring(eq + 1), "UTF-8");
                if ("gee_gt".equals(k) || ("gt".equals(k) && r.geeGt.length() == 0)) {
                    r.geeGt = v;
                } else if ("gee_challenge".equals(k) || ("challenge".equals(k) && r.geeChallenge.length() == 0)) {
                    r.geeChallenge = v;
                } else if ("recaptcha_token".equals(k)) {
                    r.recaptchaToken = v;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /** 部分分支（86214 / -105）极验参数直接在 data 里 */
    private static void fillGeeFromData(SendResult r, JSONObject d) {
        if (d == null) {
            return;
        }
        if (r.geeGt.length() == 0) {
            r.geeGt = d.optString("gee_gt", "");
        }
        if (r.geeChallenge.length() == 0) {
            r.geeChallenge = d.optString("gee_challenge", "");
        }
        if (r.geeGt.length() == 0) {
            r.geeGt = d.optString("gt", "");
        }
        if (r.geeChallenge.length() == 0) {
            r.geeChallenge = d.optString("challenge", "");
        }
        if (r.recaptchaToken.length() == 0) {
            r.recaptchaToken = d.optString("recaptcha_token", "");
        }
    }

    /**
     * POST /x/safecenter/captcha/pre 取三代极验参数（滑动验证）。
     * 主路径使用与短信发码完全一致的 SMS profile（App 签名、app-key=android64、mobi_app=android），
     * 实测服务端原生返回 recaptcha_type=geetest（三代），保证 preCapture 与 sendSms 同 appkey 上下文。
     * 若该请求异常失败，再回退纯 Web 头 preCapture 兜底（仅接受三代）。
     */
    public static SendResult preCapture() {
        SendResult r = new SendResult();
        try {
            long tsSec = System.currentTimeMillis() / 1000;
            LinkedHashMap<String, String> p = smsBaseParams(tsSec);
            JSONObject j = postForm(URL_PRE_CAPTCHA, appSign(p, SMS_APP_KEY, SMS_APP_SEC),
                    smsHeaders(), false);
            parsePreCaptureJson(r, j);
        } catch (Throwable e) {
            r.code = -1;
            r.message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        }
        if (r.hasGee()) {
            return r;
        }
        return preCaptureWebFallback();
    }

    /** 兜底：纯 Web 请求头申请三代极验（不带 App buvid / app-key / Cookie / 签名） */
    private static SendResult preCaptureWebFallback() {
        SendResult r = new SendResult();
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(URL_PRE_CAPTCHA).openConnection();
            NetWorkUtil.applySSLCompat(conn, URL_PRE_CAPTCHA);
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setUseCaches(false);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("User-Agent", NetWorkUtil.USER_AGENT_WEB);
            conn.setRequestProperty("Content-Type",
                    "application/x-www-form-urlencoded; charset=utf-8");
            conn.setRequestProperty("Referer", "https://passport.bilibili.com/");
            byte[] body = "disable_rcmd=0".getBytes("UTF-8");
            OutputStream os = conn.getOutputStream();
            os.write(body);
            os.flush();
            os.close();
            InputStream is;
            try {
                is = conn.getInputStream();
            } catch (Throwable e) {
                is = conn.getErrorStream();
            }
            StringBuilder sb = new StringBuilder();
            if (is != null) {
                try {
                    byte[] buf = new byte[1024];
                    int n;
                    while ((n = is.read(buf)) > 0) {
                        sb.append(new String(buf, 0, n, "UTF-8"));
                    }
                } finally {
                    is.close();
                }
            }
            parsePreCaptureJson(r, new JSONObject(sb.length() == 0 ? "{}" : sb.toString()));
        } catch (Throwable e) {
            r.code = -1;
            r.message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        } finally {
            if (conn != null) {
                try {
                    conn.disconnect();
                } catch (Throwable ignored) {
                }
            }
        }
        return r;
    }

    private static void parsePreCaptureJson(SendResult r, JSONObject j) {
        r.code = j.optInt("code", -1);
        r.message = j.optString("message", "");
        JSONObject d = j.optJSONObject("data");
        if (r.code == 0 && d != null) {
            String recaptchaType = d.optString("recaptcha_type", "");
            // 只接受三代 geetest；显式返回 geetest4 等类型时不送进三代渲染器
            if (recaptchaType.length() == 0 || "geetest".equals(recaptchaType)) {
                r.geeGt = d.optString("gee_gt", "");
                r.geeChallenge = d.optString("gee_challenge", "");
                r.recaptchaToken = d.optString("recaptcha_token", "");
            } else {
                r.message = "不支持的验证类型 " + recaptchaType;
            }
        }
    }

    // 验证码登录

    public static LoginResult loginBySms(String tel, String cid, String code, String captchaKey,
                                         String loginSessionId) {
        LoginResult r = new LoginResult();
        try {
            // 先取 RSA 公钥生成配对的 device_meta(AES 大写 HEX) 与 dt(RSA(K))；
            // 拿不到公钥时直接终止本次调用、绝不向服务端提交残缺画像的登录请求。
            String key = fetchWebKey();
            if (key.length() == 0) {
                r.code = -998;
                r.message = "获取登录加密公钥失败，本次未提交登录，请检查网络后重试";
                return r;
            }
            String k16 = randomString(16);
            String deviceMeta = aesCbcHex(k16, buildDeviceMetaJson());
            String dt = deviceMeta.length() > 0 ? rsaEncrypt(key, k16) : "";
            if (dt.length() == 0) {
                r.code = -997;
                r.message = "登录参数加密失败，本次未提交登录";
                return r;
            }

            long tsSec = System.currentTimeMillis() / 1000;
            LinkedHashMap<String, String> p = smsBaseParams(tsSec);
            p.put("cid", areaCode(cid));
            p.put("code", code);
            if (loginSessionId != null && loginSessionId.length() > 0) {
                p.put("login_session_id", loginSessionId);
            }
            p.put("device_meta", deviceMeta);
            p.put("dt", dt);
            p.put("from_pv", "main.my-information.my-login.0.click");
            p.put("from_url", "bilibili://user_center/mine");
            p.put("tel", tel);
            if (captchaKey != null && captchaKey.length() > 0) {
                p.put("captcha_key", captchaKey);
            }

            JSONObject j = postForm(URL_SMS_LOGIN, appSign(p, SMS_APP_KEY, SMS_APP_SEC),
                    smsHeaders(), false);
            r.code = j.optInt("code", -1);
            r.message = j.optString("message", "");
            Integer httpObj = sLastHttpStatus.get();
            int http = httpObj == null ? 200 : httpObj.intValue();
            android.util.Log.d("BiliLogin", "loginBySms http=" + http + " code=" + r.code);

            if (http == 412 || r.code == -412 || r.code == -352) {
                r.riskStopped = true;
                r.message = "触发网络风控拦截（HTTP " + (http == 412 ? 412 : Math.abs(r.code))
                        + "），请立即停止尝试、切换正常网络冷却 24~72 小时，或改用扫码登录";
                return r;
            }
            if (r.code != 0) {
                if (r.code == -105) {
                    r.message = (r.message.length() > 0 ? r.message : "人机验证校验未通过")
                            + "（-105，请改用网页登录或扫码登录，勿连续重试）";
                }
                return r;
            }

            JSONObject d = j.optJSONObject("data");
            if (d == null) {
                r.message = "登录响应缺少 data，请改用扫码或网页登录";
                return r;
            }
            int status = d.optInt("status", 0);
            String verifyUrl = d.optString("url", "");
            String dataMsg = d.optString("message", "");

            // 二次风控分流：status 非 0 或带验证 URL 时只走 H5 验证页，绝不重试登录接口
            if (verifyUrl.length() > 0 || status == 1 || status == 2 || status == 3
                    || status == 4 || status == 5 || status == 8) {
                r.needVerify = true;
                r.verifyUrl = verifyUrl;
                r.message = dataMsg.length() > 0 ? dataMsg
                        : (r.message.length() > 0 ? r.message : "需要完成官方安全验证");
                return r;
            }
            if (status != 0) {
                r.message = dataMsg.length() > 0 ? dataMsg
                        : (r.message.length() > 0 ? r.message : "登录被拦截（status=" + status + "）");
                return r;
            }

            // 凭证：data.cookie_info.cookies + 仅本次响应的 Set-Cookie（不回读本地旧账号 Cookie）
            StringBuilder sb = new StringBuilder();
            JSONObject ci = d.optJSONObject("cookie_info");
            JSONArray arr = ci == null ? null : ci.optJSONArray("cookies");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject c = arr.optJSONObject(i);
                    if (c == null) continue;
                    String n = c.optString("name", "");
                    String v = c.optString("value", "");
                    if (n.length() == 0) continue;
                    if (sb.length() > 0) sb.append("; ");
                    sb.append(n).append('=').append(v);
                }
            }
            String setPairs = sLastSetCookiePairs.get();
            if (setPairs != null && setPairs.length() > 0) {
                String[] pairs = setPairs.split("; ");
                for (int i = 0; i < pairs.length; i++) {
                    int eq = pairs[i].indexOf('=');
                    if (eq <= 0) continue;
                    String n = pairs[i].substring(0, eq);
                    if (sb.indexOf(n + "=") < 0) {
                        if (sb.length() > 0) sb.append("; ");
                        sb.append(pairs[i]);
                    }
                }
            }
            if (sb.length() == 0) {
                r.message = "服务端未返回登录凭证（Cookie），请改用扫码或网页登录";
                return r;
            }
            r.cookieString = sb.toString();
            r.ok = true;
            // 顺便保存 access_key / refresh_token（官版 token_info 字段名为 access_key）
            try {
                JSONObject ti = d.optJSONObject("token_info");
                if (ti == null) ti = d;
                if (ti != null) {
                    String at = ti.optString("access_key", "");
                    if (at.length() == 0) at = ti.optString("access_token", "");
                    String rt = ti.optString("refresh_token", "");
                    if (at.length() > 0) {
                        SharedPreferencesUtil.putString("access_key", at);
                    }
                    if (rt.length() > 0) {
                        SharedPreferencesUtil.putString(SharedPreferencesUtil.refresh_token, rt);
                    }
                }
            } catch (Throwable ignored) {
            }
        } catch (Throwable e) {
            r.ok = false;
            r.code = -1;
            r.message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        }
        return r;
    }

    /** GET /x/passport-login/web/key（带公共参数与槽位 1 sign），返回公钥 key（缓存 5 分钟） */
    private static String fetchWebKey() {
        long now = System.currentTimeMillis();
        if (sCachedWebKey.length() > 0 && now - sCachedWebKeyAt < 5 * 60 * 1000L) {
            return sCachedWebKey;
        }
        try {
            JSONObject wk = getSigned(URL_WEB_KEY, smsBaseParams(now / 1000));
            Integer httpObj = sLastHttpStatus.get();
            if (httpObj != null && httpObj.intValue() == 412) {
                return "";
            }
            if (wk.optInt("code", -1) == 0) {
                JSONObject d = wk.optJSONObject("data");
                if (d != null) {
                    String key = d.optString("key", "");
                    if (key.length() > 0) {
                        sCachedWebKey = key;
                        sCachedWebKeyAt = now;
                        return key;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    /** 官版 dt/device_meta 的设备元数据 JSON：只填真实/持久化自洽字段，不编造 WiFi 或应用列表 */
    private static String buildDeviceMetaJson() throws JSONException {
        String b = buvid();
        JSONObject o = new JSONObject();
        o.put("buvid_local", b);
        o.put("buvid", b);
        o.put("udid", deviceUdid());
        o.put("user_agent", SMS_UA);
        o.put("ts", System.currentTimeMillis());
        o.put("root", 0);
        o.put("countryIso", "CN");
        o.put("languages", new JSONArray().put("zh_CN"));
        return o.toString();
    }

    /** 稳定 16 位 hex udid（持久化，不随请求变化） */
    private static String deviceUdid() {
        try {
            String saved = SharedPreferencesUtil.getString("sms_device_udid", "");
            if (saved != null && saved.length() == 16) return saved;
            String u = md5Hex("udid:" + deviceId() + ":" + buvid()).substring(0, 16);
            SharedPreferencesUtil.putString("sms_device_udid", u);
            return u;
        } catch (Throwable e) {
            return md5Hex(String.valueOf(System.currentTimeMillis())).substring(0, 16);
        }
    }

    /** AES-128/CBC/PKCS5Padding（key 与 iv 同为 k16 的 UTF-8 字节）→ 密文大写 HEX */
    private static String aesCbcHex(String k16, String plainUtf8) {
        try {
            byte[] k = k16.getBytes("UTF-8");
            Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(k, "AES"), new IvParameterSpec(k));
            byte[] enc = c.doFinal(plainUtf8.getBytes("UTF-8"));
            return toHex(enc).toUpperCase(Locale.US);
        } catch (Throwable e) {
            android.util.Log.w("BiliSms", "aesCbcHex 失败: " + e.getMessage());
            return "";
        }
    }

    // 设备标识

    /** buvid：优先用本机已有 buvid3，没有则按 PiliPlus 规则生成并持久化 */
    public static String buvid() {
        try {
            String b = SharedPreferencesUtil.getString("buvid3", "");
            if (b != null && b.length() > 0) {
                return b;
            }
            String md5 = md5Hex(randomBytes(16));
            String gen = "XY" + md5.charAt(2) + md5.charAt(12) + md5.charAt(22) + md5;
            SharedPreferencesUtil.putString("buvid3", gen);
            return gen;
        } catch (Throwable e) {
            return "XY" + md5Hex(String.valueOf(System.currentTimeMillis()));
        }
    }

    /** 设备 id（PiliPlus LoginUtils.genDeviceId 同款算法） */
    private static String deviceName() {
        String model = safeDevicePart(DeviceUtils.getDeviceModel());
        if (model.length() > 0) {
            return model;
        }
        String manufacturer = safeDevicePart(DeviceUtils.getDeviceManufacturer());
        return manufacturer.length() == 0 ? "android" : manufacturer;
    }

    private static String devicePlatform() {
        StringBuilder sb = new StringBuilder("Android");
        String version = deviceVersion();
        if (version.length() > 0) {
            sb.append(version);
        }
        String manufacturer = safeDevicePart(DeviceUtils.getDeviceManufacturer());
        if (manufacturer.length() > 0) {
            sb.append(manufacturer);
        }
        return sb.toString();
    }

    private static String deviceVersion() {
        String release = DeviceUtils.getDeviceRelease();
        if (release == null) return "";
        try {
            java.util.regex.Matcher matcher = java.util.regex.Pattern
                    .compile("^[0-9]+").matcher(release.trim());
            return matcher.find() ? matcher.group() : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String safeDevicePart(String value) {
        return value == null ? "" : value.replaceAll("\\s+", "");
    }

    public static String deviceId() {
        try {
            String saved = SharedPreferencesUtil.getString("app_device_id", "");
            if (saved != null && saved.length() > 0) {
                return saved;
            }
            byte[] bytes = new byte[32];
            Random rnd = new Random();
            for (int i = 0; i < 16; i++) {
                bytes[i] = (byte) rnd.nextInt(256);
            }
            java.util.Calendar c = java.util.Calendar.getInstance();
            bytes[16] = (byte) bcd(c.get(java.util.Calendar.YEAR) / 100);
            bytes[17] = (byte) bcd(c.get(java.util.Calendar.YEAR) % 100);
            bytes[18] = (byte) bcd(c.get(java.util.Calendar.MONTH) + 1);
            bytes[19] = (byte) bcd(c.get(java.util.Calendar.DAY_OF_MONTH));
            bytes[20] = (byte) bcd(c.get(java.util.Calendar.HOUR_OF_DAY));
            bytes[21] = (byte) bcd(c.get(java.util.Calendar.MINUTE));
            bytes[22] = (byte) bcd(c.get(java.util.Calendar.SECOND));
            for (int i = 23; i < 31; i++) {
                bytes[i] = (byte) rnd.nextInt(256);
            }
            int sum = 0;
            for (int i = 0; i < 31; i++) {
                sum += bytes[i] & 0xFF;
            }
            String check = String.format("%02x", sum & 0xFF);
            String id = md5Hex(bytes) + check;
            SharedPreferencesUtil.putString("app_device_id", id);
            return id;
        } catch (Throwable e) {
            return md5Hex(String.valueOf(System.nanoTime()));
        }
    }

    private static int bcd(int dec) {
        return ((dec / 10) << 4) | (dec % 10);
    }

    // 签名 / 加密 / 网络

    /** AppSign：加 appkey/ts → 按 key 字典序排序 → k=v&... + appsec → md5 */
    public static LinkedHashMap<String, String> appSign(LinkedHashMap<String, String> params) {
        return appSign(params, APP_KEY, APP_SEC);
    }

    /** AppSign（指定 appkey/appsec）；ts 已由调用方生成时保持同一值 */
    public static LinkedHashMap<String, String> appSign(LinkedHashMap<String, String> params,
                                                        String appKey, String appSec) {
        params.put("appkey", appKey);
        if (!params.containsKey("ts")) {
            params.put("ts", String.valueOf(System.currentTimeMillis() / 1000));
        }
        TreeMap<String, String> sorted = new TreeMap<String, String>(params);
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : sorted.entrySet()) {
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(urlEncode(e.getKey()));
            sb.append('=');
            sb.append(urlEncode(e.getValue()));
        }
        params.put("sign", md5Hex(sb.toString() + appSec));
        return params;
    }

    public static String md5Hex(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            return toHex(md.digest(s.getBytes("UTF-8")));
        } catch (Throwable e) {
            return "";
        }
    }

    private static String md5Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            return toHex(md.digest(data));
        } catch (Throwable e) {
            return "";
        }
    }

    private static String toHex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) {
            String h = Integer.toHexString(x & 0xFF);
            if (h.length() == 1) {
                sb.append('0');
            }
            sb.append(h);
        }
        return sb.toString();
    }

    private static byte[] randomBytes(int n) {
        byte[] b = new byte[n];
        new Random().nextBytes(b);
        return b;
    }

    private static String randomString(int n) {
        String chars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
        Random rnd = new Random();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            sb.append(chars.charAt(rnd.nextInt(chars.length())));
        }
        return sb.toString();
    }

    /** RSA(PKCS1) 加密并 base64（dt 参数）。Base64 用纯 Java 实现，兼容 API < 8。 */
    private static String rsaEncrypt(String pemKey, String plain) {
        try {
            String body = pemKey.replace("-----BEGIN PUBLIC KEY-----", "")
                    .replace("-----END PUBLIC KEY-----", "")
                    .replaceAll("\\s", "");
            byte[] der = base64Decode(body);
            PublicKey pub = KeyFactory.getInstance("RSA")
                    .generatePublic(new X509EncodedKeySpec(der));
            Cipher c = Cipher.getInstance("RSA/ECB/PKCS1Padding");
            c.init(Cipher.ENCRYPT_MODE, pub);
            return base64Encode(c.doFinal(plain.getBytes("UTF-8")));
        } catch (Throwable e) {
            android.util.Log.w("BiliSms", "rsaEncrypt 失败: " + e.getMessage());
            return "";
        }
    }

    /** SMS profile 请求头（与官版 8.91.1 AuthInterceptor 对齐：原版 UA、Buvid 与 body 一致） */
    private static List<String> smsHeaders() {
        List<String> h = new ArrayList<String>();
        h.add("User-Agent");
        h.add(SMS_UA);
        h.add("Buvid");
        h.add(buvid());
        h.add("Content-Type");
        h.add("application/x-www-form-urlencoded");
        return h;
    }

    /** 官方 trace-id 格式 {32位hex}:{后16位hex}:0:0，每次请求随机生成（嵌入时间戳高三字节） */
    private static String newTraceId() {
        byte[] b = randomBytes(16);
        int ts = (int) (System.currentTimeMillis() / 1000L);
        for (int i = 15; i >= 13; i--) {
            ts = ts >> 8;
            b[i] = (byte) (ts & 0xFF);
        }
        String hex = toHex(b);
        return hex + ":" + hex.substring(16) + ":0:0";
    }

    /** B站 AppSign 要求 RFC3986 编码（A-Za-z0-9-_.~ 保留，空格 %20，* %2A，~ 不转义） */
    private static String urlEncode(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8")
                    .replace("+", "%20").replace("*", "%2A").replace("%7E", "~");
        } catch (Throwable e) {
            return s == null ? "" : s;
        }
    }

    /** 按槽位 1 签名的 GET 请求（公共参数 + sign 放入 query，与官版 GET 一致） */
    private static JSONObject getSigned(String baseUrl, LinkedHashMap<String, String> params) throws Exception {
        LinkedHashMap<String, String> signed = appSign(params, SMS_APP_KEY, SMS_APP_SEC);
        TreeMap<String, String> sorted = new TreeMap<String, String>(signed);
        StringBuilder query = new StringBuilder();
        for (Map.Entry<String, String> e : sorted.entrySet()) {
            if (query.length() > 0) query.append('&');
            query.append(urlEncode(e.getKey())).append('=').append(urlEncode(e.getValue()));
        }
        String url = baseUrl + (baseUrl.indexOf('?') >= 0 ? '&' : '?') + query.toString();
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            NetWorkUtil.applySSLCompat(conn, url);
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(15000);
            List<String> h = smsHeaders();
            for (int i = 0; i + 1 < h.size(); i += 2) {
                if (!"Content-Type".equals(h.get(i))) {
                    conn.setRequestProperty(h.get(i), h.get(i + 1));
                }
            }
            String text = readBody(conn);
            return parseJsonObject(text);
        } finally {
            conn.disconnect();
        }
    }

    /** 表单 POST（App 端接口）；只记录本次 Set-Cookie 供登录成功拼装，不提前污染全局 Cookie */
    private static JSONObject postForm(String url, LinkedHashMap<String, String> params,
                                       List<String> headers, boolean attachCookie)
            throws Exception {
        sLastSetCookiePairs.set(null);
        StringBuilder body = new StringBuilder();
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (body.length() > 0) {
                body.append('&');
            }
            body.append(urlEncode(e.getKey())).append('=').append(urlEncode(e.getValue()));
        }
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            NetWorkUtil.applySSLCompat(conn, url);
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setUseCaches(false);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=utf-8");
            if (headers != null) {
                for (int i = 0; i + 1 < headers.size(); i += 2) {
                    conn.setRequestProperty(headers.get(i), headers.get(i + 1));
                }
            }
            if (attachCookie) {
                String ck = NetWorkUtil.getCookieString();
                if (ck != null && ck.length() > 0) {
                    conn.setRequestProperty("Cookie", ck);
                }
            }
            OutputStream os = conn.getOutputStream();
            os.write(body.toString().getBytes("UTF-8"));
            os.flush();
            os.close();
            String text = readBody(conn);
            collectSetCookies(conn);
            return parseJsonObject(text);
        } finally {
            conn.disconnect();
        }
    }

    private static String readBody(HttpURLConnection conn) throws Exception {
        int status = conn.getResponseCode();
        sLastHttpStatus.set(status);
        InputStream is;
        try {
            is = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
        } catch (Throwable e) {
            is = null;
        }
        if (is == null) {
            try {
                is = status >= 400 ? conn.getInputStream() : conn.getErrorStream();
            } catch (Throwable e2) {
                is = null;
            }
        }
        StringBuilder sb = new StringBuilder();
        if (is != null) {
            try {
                byte[] buf = new byte[1024];
                int n;
                while ((n = is.read(buf)) > 0) {
                    sb.append(new String(buf, 0, n, "UTF-8"));
                }
            } finally {
                try { is.close(); } catch (Throwable ignored) {}
            }
        }
        return sb.toString();
    }

    private static JSONObject parseJsonObject(String text) {
        try {
            String t = text == null ? "" : text.trim();
            if (t.startsWith("{")) return new JSONObject(t);
        } catch (Throwable ignored) {
        }
        try {
            JSONObject o = new JSONObject();
            Integer st = sLastHttpStatus.get();
            int code = st != null && st == 412 ? 412 : -1;
            o.put("code", code);
            o.put("message", "非 JSON 响应或 HTTP 错误（HTTP " + (st != null ? st : -1) + "）");
            return o;
        } catch (Throwable ignored) {
            return new JSONObject();
        }
    }

    /** 收集本次响应 Set-Cookie 键值对（仅写入当前线程变量，全局落库由 LoginHelper 成功后再做） */
    private static void collectSetCookies(HttpURLConnection conn) {
        try {
            StringBuilder sb = new StringBuilder();
            Map<String, List<String>> fields = conn.getHeaderFields();
            if (fields == null) return;
            for (Map.Entry<String, List<String>> e : fields.entrySet()) {
                String k = e.getKey();
                if (k != null && "Set-Cookie".equalsIgnoreCase(k)) {
                    for (String val : e.getValue()) {
                        if (val == null) continue;
                        String part = val.split(";")[0].trim();
                        if (part.indexOf('=') > 0) {
                            if (sb.length() > 0) sb.append("; ");
                            sb.append(part);
                        }
                    }
                }
            }
            sLastSetCookiePairs.set(sb.toString());
        } catch (Throwable ignored) {
        }
    }

    /** 把 cookie_info 拼出的登录 Cookie 写入本地存储 */
    public static void storeLoginCookies(String cookieString) {
        if (cookieString == null || cookieString.length() == 0) {
            return;
        }
        NetWorkUtil.setCookieString(cookieString);
        SharedPreferencesUtil.putString(SharedPreferencesUtil.cookies, NetWorkUtil.getCookieString());
        NetWorkUtil.refreshHeaders();
        NetWorkUtil.syncLoginState();
    }

    // Base64

    private static final char[] BASE64_CHARS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();

    private static String base64Encode(byte[] data) {
        if (data == null) return "";
        StringBuilder sb = new StringBuilder((data.length + 2) / 3 * 4);
        int i = 0;
        while (i < data.length) {
            int b0 = data[i++] & 0xFF;
            int b1 = i < data.length ? data[i++] & 0xFF : -1;
            int b2 = i < data.length ? data[i++] & 0xFF : -1;
            sb.append(BASE64_CHARS[b0 >> 2]);
            sb.append(BASE64_CHARS[((b0 & 0x03) << 4) | (b1 == -1 ? 0 : (b1 >> 4))]);
            sb.append(b1 == -1 ? '=' : BASE64_CHARS[((b1 & 0x0F) << 2) | (b2 == -1 ? 0 : (b2 >> 6))]);
            sb.append(b2 == -1 ? '=' : BASE64_CHARS[b2 & 0x3F]);
        }
        return sb.toString();
    }

    private static byte[] base64Decode(String s) {
        if (s == null) return new byte[0];
        s = s.replaceAll("[^A-Za-z0-9+/]", "");
        int len = s.length();
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(len * 3 / 4 + 3);
        int buf = 0, bits = 0;
        for (int i = 0; i < len; i++) {
            int v = indexOfChar(s.charAt(i));
            if (v < 0) continue;
            buf = (buf << 6) | v;
            bits += 6;
            if (bits >= 8) {
                bits -= 8;
                out.write((buf >> bits) & 0xFF);
            }
        }
        return out.toByteArray();
    }

    private static int indexOfChar(char c) {
        if (c >= 'A' && c <= 'Z') return c - 'A';
        if (c >= 'a' && c <= 'z') return c - 'a' + 26;
        if (c >= '0' && c <= '9') return c - '0' + 52;
        if (c == '+') return 62;
        if (c == '/') return 63;
        return -1;
    }
}
