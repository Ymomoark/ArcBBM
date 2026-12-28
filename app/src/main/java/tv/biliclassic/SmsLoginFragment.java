package tv.biliclassic;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.support.v4.app.Fragment;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;

import tv.biliclassic.api.LoginApi;
import tv.biliclassic.util.GeetestDialog;
import tv.biliclassic.util.KeyBindingUtil;
import tv.biliclassic.util.LoginHelper;
import tv.biliclassic.util.MsgUtil;
import tv.biliclassic.util.SharedPreferencesUtil;

/**
 * 短信验证码登录（app 端接口，人机验证为滑动类型）。
 * 逻辑移植自 BiliMD LoginActivity/LoginApi，界面改为 BiliClassic 的 XML 风格。
 */
public class SmsLoginFragment extends Fragment {

    private EditText telEd;
    private EditText codeEd;
    private TextView sendBtn;
    private Button loginBtn;
    private Button clearBtn;
    private TextView status;
    private TextView ccText;

    private String mArea = "86";

    private Handler mUi;
    private boolean fromSetup = false;
    private boolean isDestroyed = false;
    private boolean mSending = false;
    private boolean mLoggingIn = false;
    private GeetestDialog mCaptchaDialog;
    private Runnable mCountdownTick;

    // 跨 View/Tab 重建保留冷却与 captcha_key，避免切 Tab 或旋转屏幕后丢失发码会话
    private static long sNextSmsAllowedAtMs = 0L;
    private static String sCaptchaKey = "";
    private static String sLoginSessionId = "";
    private static String sSessionTel = "";
    private static String sSessionArea = "";
    private static boolean sSmsSentOk = false;
    /** 登录连续失败/硬风控熔断：30 分钟内提示改用扫码或网页登录，防账号被推进深风控 */
    private static String sFailLockTelKey = "";
    private static long sNextLoginAllowedAtMs = 0L;
    private static int sLoginFailCount = 0;
    /** 命中 86104 的号码锁，修改手机号或区号后才允许重新尝试，防连点刷风控 */
    private static String sBlockedTelKey = "";

    private static final String KEY_AREA = "sms_area_code";
    private static final String[][] AREA_CODES = {
            {"86", "中国大陆"},
            {"852", "香港"},
            {"853", "澳门"},
            {"886", "台湾"},
            {"1", "美国/加拿大"},
            {"81", "日本"},
            {"82", "韩国"},
            {"66", "泰国"},
            {"65", "新加坡"},
            {"60", "马来西亚"},
            {"61", "澳大利亚"},
            {"44", "英国"},
            {"49", "德国"},
            {"33", "法国"},
            {"7", "俄罗斯"},
            {"91", "印度"},
    };

    // 遥控器按键导航
    private final ArrayList<View> mNavViews = new ArrayList<View>();
    private int mNavIndex = -1;

    public SmsLoginFragment() {
    }

    public static SmsLoginFragment newInstance(boolean fromSetup) {
        Bundle args = new Bundle();
        args.putBoolean("from_setup", fromSetup);
        SmsLoginFragment f = new SmsLoginFragment();
        f.setArguments(args);
        return f;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mUi = new Handler(Looper.getMainLooper());
        Bundle b = getArguments();
        if (b != null) {
            mVerifyUrl = b.getString(ARG_VERIFY_URL, "");
            mVerifyBuvid = b.getString(ARG_BUVID, "");
        }
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        isDestroyed = false;
        View view = inflater.inflate(R.layout.fragment_sms_login, container, false);
        telEd = (EditText) view.findViewById(R.id.sms_tel);
        codeEd = (EditText) view.findViewById(R.id.sms_code);
        sendBtn = (TextView) view.findViewById(R.id.sms_send);
        loginBtn = (Button) view.findViewById(R.id.sms_login);
        clearBtn = (Button) view.findViewById(R.id.sms_clear);
        status = (TextView) view.findViewById(R.id.sms_status);
        ccText = (TextView) view.findViewById(R.id.sms_cc);
        mArea = SharedPreferencesUtil.getString(KEY_AREA, "86");
        if (mArea == null || mArea.length() == 0) {
            mArea = "86";
        }
        ccText.setText("+" + mArea);
        ccText.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAreaDialog();
            }
        });

        clearBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                telEd.setText("");
                codeEd.setText("");
                telEd.requestFocus();
            }
        });

        sendBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mSending) {
                    return;
                }
                String tel = currentTelDigits();
                if (!isTelValid(tel)) {
                    return;
                }
                if (isCurrentTelBlocked()) {
                    setStatus("该手机号短信通道已被风控（86104），请改用扫码登录，或换手机号/等待 1~3 天冷却");
                    return;
                }
                if (sNextSmsAllowedAtMs - System.currentTimeMillis() > 0) {
                    startSmsCountdown();
                    return;
                }
                mSending = true;
                // 发码请求期间保留上一次成功的 captcha_key/sessionId 配对：
                // 若服务端返回 1003（60s CD 内已发过码），仍可凭原配对直接登录已收到的短信。
                sendBtn.setEnabled(false);
                requestSmsCodeApp(tel, mArea, LoginApi.newLoginSessionId());
            }
        });

        // 号码被 86104 锁定后，用户修改手机号即解除本地锁定（与登录态会话解耦）
        telEd.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                if (sBlockedTelKey.length() > 0 && !isCurrentTelBlocked()) {
                    sBlockedTelKey = "";
                    startSmsCountdown();
                }
                sFailLockTelKey = "";
                sLoginFailCount = 0;
            }
        });

        loginBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mLoggingIn) {
                    return;
                }
                String tel = telEd.getText() == null ? "" : telEd.getText().toString().trim().replaceAll("[^0-9]", "");
                String code = codeEd.getText() == null ? "" : codeEd.getText().toString().trim();
                if (!isTelValid(tel)) {
                    return;
                }
                String loginKey = mArea + "_" + tel;
                long loginRemain = sNextLoginAllowedAtMs - System.currentTimeMillis();
                if (sFailLockTelKey.equals(loginKey) && loginRemain > 0) {
                    Toast.makeText(getActivity(), "为保护账号已暂停该号登录尝试（剩余 "
                            + (int) ((loginRemain + 59999L) / 60000L) + " 分钟），请改用扫码或网页登录",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                if (code.length() == 0) {
                    Toast.makeText(getActivity(), "请输入短信验证码", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!sSmsSentOk && sCaptchaKey.length() == 0) {
                    Toast.makeText(getActivity(), "请先点击获取短信验证码", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (sSessionTel.length() > 0
                        && (!tel.equals(sSessionTel) || !mArea.equals(sSessionArea))) {
                    Toast.makeText(getActivity(), "手机号或区号已修改，请重新获取验证码", Toast.LENGTH_SHORT).show();
                    return;
                }
                mLoggingIn = true;
                loginBtn.setEnabled(false);
                loginBySmsApp(tel, code, mArea, sCaptchaKey, sLoginSessionId);
            }
        });

        rebuildNavViews();
        startSmsCountdown();
        return view;
    }

    @Override
    public void onDestroyView() {
        isDestroyed = true;
        if (mUi != null) mUi.removeCallbacksAndMessages(null);
        if (mCaptchaDialog != null) {
            mCaptchaDialog.dismiss();
            mCaptchaDialog = null;
        }
        mSending = false;
        mLoggingIn = false;
        super.onDestroyView();
    }

    // ===== 发送验证码 =====

    private void requestSmsCodeApp(final String tel, final String area, final String sessionId) {
        setStatus("正在请求短信验证码…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                LoginApi.SendResult r = LoginApi.sendSms(tel, area, sessionId, null, null, null, null);
                handleFirstSendResult(r, tel, area, sessionId);
            }
        }).start();
    }

    /** 首批发码结果分流：不再对 86104 / 1003 / 1002 / 86203 误弹滑块，避免越滑越风控 */
    private void handleFirstSendResult(LoginApi.SendResult r, String tel, String area,
                                       final String sessionId) {
        if (r.ok) {
            smsSentUi(r.captchaKey, sessionId, tel, area);
            return;
        }
        if (r.alreadySent) {
            smsAlreadySentUi(tel, area, sessionId);
            return;
        }
        if (r.wafBlocked) {
            sNextSmsAllowedAtMs = System.currentTimeMillis() + 30 * 60 * 1000L;
            mUi.post(new Runnable() {
                @Override
                public void run() {
                    mSending = false;
                    if (sendBtn != null) sendBtn.setEnabled(false);
                    setStatus("触发网络风控（HTTP 412），已暂停发码 30 分钟。请换正常网络冷却，或直接改用扫码登录");
                    startSmsCountdown();
                }
            });
            return;
        }
        if (r.riskBlocked) {
            sendFailedUi(r.code, r.message, true, tel, area);
            return;
        }
        if (!r.needGeetest) {
            sendFailedUi(r.code, r.message, false, tel, area);
            return;
        }

        // 需要人机验证：优先用本次发码响应自带的极验三元组（绑定本次 recaptcha_token）；
        // 2400 / 缺少完整参数时走 SMS profile 的 preCapture，滑块三元组与回传 token 始终取自同一来源。
        LoginApi.SendResult cap = null;
        if (r.hasGee() && r.code != 2400) {
            cap = r;
        } else {
            LoginApi.SendResult pre = LoginApi.preCapture();
            if (pre.hasGee()) {
                cap = pre;
            }
        }
        if (cap == null || !cap.hasGee()) {
            sendFailedUi(r.code, "未获取到三代滑块参数（当前可能仅下发新版验证），请改用扫码登录或网页登录",
                    false, tel, area);
            return;
        }
        showCaptchaAndResend(tel, area, sessionId, cap);
    }

    private void showCaptchaAndResend(final String tel, final String area,
                                      final String sessionId, final LoginApi.SendResult cap) {
        mUi.post(new Runnable() {
            @Override
            public void run() {
                if (isDestroyed || getActivity() == null) {
                    mSending = false;
                    return;
                }
                setStatus("需要完成滑动验证…");
                mCaptchaDialog = GeetestDialog.show(getActivity(), cap.geeGt, cap.geeChallenge,
                        new GeetestDialog.Callback() {
                            @Override
                            public void onSuccess(final String c2, final String validate,
                                                  final String seccode) {
                                mCaptchaDialog = null;
                                if (isDestroyed || getActivity() == null) {
                                    mSending = false;
                                    return;
                                }
                                setStatus("验证通过，正在发送…");
                                new Thread(new Runnable() {
                                    @Override
                                    public void run() {
                                        LoginApi.SendResult r2 = LoginApi.sendSms(
                                                tel, area, sessionId, c2, validate, seccode,
                                                cap.recaptchaToken);
                                        if (r2.ok) {
                                            smsSentUi(r2.captchaKey, sessionId, tel, area);
                                        } else if (r2.alreadySent) {
                                            smsAlreadySentUi(tel, area, sessionId);
                                        } else if (r2.riskBlocked) {
                                            sendFailedUi(r2.code, r2.message, true, tel, area);
                                        } else {
                                            // 含 2406 极验出错/滑块未生效等：提示用户重试，不自动连环重发
                                            sendFailedUi(r2.code, r2.message, false, tel, area);
                                        }
                                    }
                                }).start();
                            }

                            @Override
                            public void onFail(String m) {
                                mSending = false;
                                mCaptchaDialog = null;
                                if (isDestroyed || getActivity() == null) {
                                    return;
                                }
                                if (sendBtn != null) {
                                    sendBtn.setEnabled(!isCurrentTelBlocked()
                                            && sNextSmsAllowedAtMs - System.currentTimeMillis() <= 0);
                                }
                                setStatus("人机验证未完成：" + m);
                            }
                        });
            }
        });
    }

    private void smsSentUi(final String captchaKey, final String sessionId,
                           final String tel, final String area) {
        sCaptchaKey = captchaKey == null ? "" : captchaKey;
        sLoginSessionId = sessionId == null ? "" : sessionId;
        sSessionTel = tel == null ? "" : tel;
        sSessionArea = area == null ? "" : area;
        sSmsSentOk = true;
        sNextSmsAllowedAtMs = System.currentTimeMillis() + 60 * 1000L;
        mUi.post(new Runnable() {
            @Override
            public void run() {
                mSending = false;
                if (isDestroyed || getActivity() == null) {
                    return;
                }
                Toast.makeText(getActivity(), "验证码已发送，请查收短信", Toast.LENGTH_SHORT).show();
                startSmsCountdown();
                setStatus("验证码已发送（5 分钟内有效）");
            }
        });
    }

    /** code=1003：60s CD 内已发过码，提示查收并进入倒计时，不当作失败诱导再点 */
    private void smsAlreadySentUi(final String tel, final String area, final String sessionId) {
        // 不改写已缓存的 captcha_key/login_session_id 配对，保留原发码会话供登录使用
        sNextSmsAllowedAtMs = System.currentTimeMillis() + 60 * 1000L;
        mUi.post(new Runnable() {
            @Override
            public void run() {
                mSending = false;
                if (isDestroyed || getActivity() == null) {
                    return;
                }
                Toast.makeText(getActivity(), "验证码此前已发送，请注意查收短信", Toast.LENGTH_SHORT).show();
                startSmsCountdown();
                setStatus("验证码已发送，请查收短信（60 秒内勿重复获取）");
            }
        });
    }

    private void sendFailedUi(final int code, final String msg, final boolean blocked,
                              final String tel, final String area) {
        mUi.post(new Runnable() {
            @Override
            public void run() {
                mSending = false;
                if (isDestroyed || getActivity() == null) {
                    return;
                }
                if (blocked) {
                    sBlockedTelKey = area + "_" + tel;
                    if (sendBtn != null) {
                        sendBtn.setText("已风控");
                        sendBtn.setEnabled(false);
                    }
                    setStatus("该手机号短信通道已被风控（" + code + "），请改用扫码登录，"
                            + "或换手机号/等待 1~3 天冷却。请勿反复重试");
                    return;
                }
                if (sendBtn != null) {
                    sendBtn.setText(R.string.login_sms_send);
                    sendBtn.setEnabled(sNextSmsAllowedAtMs - System.currentTimeMillis() <= 0);
                }
                if (code == 86203) {
                    setStatus("短信发送次数已达上限（86203），请稍后或明日再试，也可改用扫码登录");
                } else if (code == 1002) {
                    setStatus("手机号格式不正确（1002）：" + msg);
                } else {
                    setStatus("发送失败 (" + code + ") " + msg + "（请稍候重试或改用扫码登录）");
                }
            }
        });
    }

    private String currentTelDigits() {
        if (telEd == null || telEd.getText() == null) {
            return "";
        }
        return telEd.getText().toString().trim().replaceAll("[^0-9]", "");
    }

    private boolean isCurrentTelBlocked() {
        if (sBlockedTelKey.length() == 0) {
            return false;
        }
        String cur = mArea + "_" + currentTelDigits();
        return sBlockedTelKey.equals(cur);
    }

    private void startSmsCountdown() {
        if (mUi == null || sendBtn == null) {
            return;
        }
        if (mCountdownTick != null) {
            mUi.removeCallbacks(mCountdownTick);
        }
        mCountdownTick = new Runnable() {
            @Override
            public void run() {
                if (isDestroyed || getActivity() == null || sendBtn == null) {
                    return;
                }
                long remainMs = sNextSmsAllowedAtMs - System.currentTimeMillis();
                if (remainMs <= 0) {
                    if (isCurrentTelBlocked()) {
                        sendBtn.setText("已风控");
                        sendBtn.setEnabled(false);
                    } else {
                        sendBtn.setText(R.string.login_sms_send);
                        sendBtn.setEnabled(!mSending);
                    }
                    return;
                }
                int leftSec = (int) ((remainMs + 999) / 1000);
                sendBtn.setText(leftSec + "s 后重发");
                sendBtn.setEnabled(false);
                mUi.postDelayed(this, 1000);
            }
        };
        mUi.post(mCountdownTick);
    }

    // ===== 验证码登录 =====

    private void loginBySmsApp(final String tel, final String code, final String area,
                               final String captchaKey, final String loginSessionId) {
        setStatus("正在登录…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final LoginApi.LoginResult r = LoginApi.loginBySms(tel, area, code, captchaKey, loginSessionId);
                if (!r.ok) {
                    final String m = "(" + r.code + ") " + r.message;
                    mUi.post(new Runnable() {
                        @Override
                        public void run() {
                            mLoggingIn = false;
                            if (isDestroyed || getActivity() == null) {
                                return;
                            }
                            if (loginBtn != null) {
                                loginBtn.setEnabled(true);
                            }
                            if (r.needVerify && r.verifyUrl != null && r.verifyUrl.length() > 0) {
                                openRiskVerifyPage(r.verifyUrl);
                                return;
                            }
                            String key = area + "_" + tel;
                            long remain = sNextLoginAllowedAtMs - System.currentTimeMillis();
                            if (r.riskStopped || (sFailLockTelKey.equals(key) && remain > 0)) {
                                sFailLockTelKey = key;
                                sNextLoginAllowedAtMs = System.currentTimeMillis() + 30 * 60 * 1000L;
                                setStatus("已触发风控/暂停保护，请停止重试、更换网络并冷却，或改用扫码登录：" + m);
                                return;
                            }
                            if (!sFailLockTelKey.equals(key)) {
                                sFailLockTelKey = key;
                                sLoginFailCount = 0;
                            }
                            sLoginFailCount++;
                            if (sLoginFailCount >= 3) {
                                sNextLoginAllowedAtMs = System.currentTimeMillis() + 30 * 60 * 1000L;
                                setStatus("连续登录失败已达 3 次，为保护账号已暂停该号登录 30 分钟，请改用扫码/网页登录（" + m + "）");
                                return;
                            }
                            setStatus("登录失败 " + m);
                        }
                    });
                    return;
                }
                // 重置该号连续失败计数
                sLoginFailCount = 0;
                sFailLockTelKey = "";
                // 只校验本次响应返回的凭证，绝不回退到本地旧账号 Cookie 误判成功
                final String cookie = r.cookieString == null ? "" : r.cookieString.trim();
                mUi.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isDestroyed || getActivity() == null) {
                            mLoggingIn = false;
                            return;
                        }
                        if (LoginHelper.hasValidCookie(cookie)) {
                            setStatus("登录成功，正在校验…");
                            LoginHelper.verifyThenSave(getActivity(), cookie, new LoginHelper.Callback() {
                                @Override
                                public void onResult(boolean ok, String msg) {
                                    if (isDestroyed || getActivity() == null) {
                                        mLoggingIn = false;
                                        return;
                                    }
                                    if (ok) {
                                        mLoggingIn = false;
                                        onLoginSuccess();
                                    } else {
                                        mLoggingIn = false;
                                        if (loginBtn != null) {
                                            loginBtn.setEnabled(true);
                                        }
                                        setStatus(msg);
                                    }
                                }
                            });
                        } else {
                            mLoggingIn = false;
                            if (loginBtn != null) {
                                loginBtn.setEnabled(true);
                            }
                            setStatus("登录成功但未获取到有效凭证，请改用扫码登录或网页登录");
                        }
                    }
                });
            }
        }).start();
    }

    /** 内嵌 WebView 打开官版二次验证页（官版原生做法），H5 页面自行处理滑块/短信验证并回写 Cookie */
    private void openRiskVerifyPage(String verifyUrl) {
        setStatus("需要完成官方安全验证，请在打开的页面中完成验证");
        WebLoginFragment wf = WebLoginFragment.newInstanceForVerify(fromSetup, verifyUrl, LoginApi.buvid());
        getActivity().getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.fragment_container, wf)
                .addToBackStack("risk_verify")
                .commitAllowingStateLoss();
    }

    private void onLoginSuccess() {
        if (isDestroyed || getActivity() == null) {
            return;
        }
        MsgUtil.showMsg(getActivity(), "登录成功");
        getActivity().setResult(Activity.RESULT_OK);
        getActivity().finish();
    }

    private boolean isTelValid(String tel) {
        if ("86".equals(mArea)) {
            if (tel.length() != 11) {
                Toast.makeText(getActivity(), "请输入 11 位手机号", Toast.LENGTH_SHORT).show();
                return false;
            }
        } else if (tel.length() < 6 || tel.length() > 15) {
            Toast.makeText(getActivity(), "手机号格式不正确", Toast.LENGTH_SHORT).show();
            return false;
        }
        return true;
    }

    private void showAreaDialog() {
        if (getActivity() == null) {
            return;
        }
        android.content.Context ctx = tv.biliclassic.util.SdkHelper.dialogContext(
                tv.biliclassic.util.DialogUtil.wrap(getActivity()));
        String[] items = new String[AREA_CODES.length];
        int checked = 0;
        for (int i = 0; i < AREA_CODES.length; i++) {
            items[i] = "+" + AREA_CODES[i][0] + "  " + AREA_CODES[i][1];
            if (AREA_CODES[i][0].equals(mArea)) {
                checked = i;
            }
        }
        new android.app.AlertDialog.Builder(ctx)
                .setTitle("选择区号")
                .setSingleChoiceItems(items, checked, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        String newArea = AREA_CODES[which][0];
                        if (!mArea.equals(newArea)) {
                            mArea = newArea;
                            sCaptchaKey = "";
                            sLoginSessionId = "";
                            sSmsSentOk = false;
                            sBlockedTelKey = "";
                            sFailLockTelKey = "";
                            sLoginFailCount = 0;
                            startSmsCountdown();
                        }
                        SharedPreferencesUtil.putString(KEY_AREA, mArea);
                        if (ccText != null) {
                            ccText.setText("+" + mArea);
                        }
                        dialog.dismiss();
                    }
                })
                .show();
    }

    private void setStatus(final String msg) {
        mUi.post(new Runnable() {
            @Override
            public void run() {
                if (status != null) {
                    status.setText(msg);
                }
            }
        });
    }

    // ===== 遥控器按键导航 =====

    private void rebuildNavViews() {
        mNavViews.clear();
        if (ccText != null) mNavViews.add(ccText);
        if (telEd != null) mNavViews.add(telEd);
        if (codeEd != null) mNavViews.add(codeEd);
        if (sendBtn != null) mNavViews.add(sendBtn);
        if (loginBtn != null) mNavViews.add(loginBtn);
        if (clearBtn != null) mNavViews.add(clearBtn);
        if (mNavViews.size() > 0 && mNavIndex < 0) {
            mNavIndex = 0;
        }
        if (mNavIndex >= mNavViews.size()) {
            mNavIndex = mNavViews.size() - 1;
        }
    }

    /** 供 LoginActivity 调用：上下移动光标，确认键触发/聚焦。左右键留给切 Tab。 */
    public boolean handleRemoteKey(KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN) {
            return false;
        }
        int action = KeyBindingUtil.classify(event.getKeyCode());
        if (action != KeyBindingUtil.ACTION_UP
                && action != KeyBindingUtil.ACTION_DOWN
                && action != KeyBindingUtil.ACTION_CONFIRM) {
            return false;
        }
        if (mNavViews.size() == 0) {
            rebuildNavViews();
        }
        if (mNavViews.size() == 0) {
            return false;
        }
        if (mNavIndex < 0 || mNavIndex >= mNavViews.size()) {
            mNavIndex = 0;
        }
        if (event.getRepeatCount() != 0) {
            return true;
        }
        if (action == KeyBindingUtil.ACTION_UP) {
            mNavIndex = Math.max(0, mNavIndex - 1);
            applyNavHighlight();
        } else if (action == KeyBindingUtil.ACTION_DOWN) {
            mNavIndex = Math.min(mNavViews.size() - 1, mNavIndex + 1);
            applyNavHighlight();
        } else {
            View v = mNavViews.get(mNavIndex);
            if (v == null) {
                return true;
            }
            if (v instanceof EditText) {
                v.requestFocus();
            } else if (v.isEnabled()) {
                // performClick 不检查 disabled 状态，倒计时/发送中必须在这里拦截
                v.performClick();
            }
        }
        return true;
    }

    private void applyNavHighlight() {
        for (int i = 0; i < mNavViews.size(); i++) {
            View v = mNavViews.get(i);
            if (v == null) continue;
            if (v instanceof EditText) {
                if (i == mNavIndex) {
                    v.requestFocus();
                }
            } else if (v == loginBtn || v == clearBtn) {
                // Holo 按钮：按下态高亮（selector 的 state_pressed）
                v.setPressed(i == mNavIndex);
            } else if (v == sendBtn || v == ccText) {
                // 链接式“获取验证码”：选中加深
                ((TextView) v).setTextColor(i == mNavIndex ? 0xFFA94E80 : 0xFFD86DA5);
            }
        }
    }
}
