package com.boss.hyperosdebloater;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

public class MainActivity extends Activity {

    static class Fav {
        String name, pkg;
        boolean risky; String riskNote = "";
        CheckBox cb; TextView status;
        Fav(String n, String p) { name = n; pkg = p; }
    }
    static class AppInfo {
        String name, pkg; boolean system;
    }
    static class Job {
        Fav fav; int user;
        Job(Fav f, int u) { fav = f; user = u; }
        String spaceLabel() { return user == 0 ? "主空间" : "双开空间(user " + user + ")"; }
    }
    enum Op {
        UNINSTALL("卸载"), RESTORE("恢复"), DISABLE("冻结"), ENABLE("解冻");
        final String label; Op(String l) { label = l; }
    }

    private static final Map<String, String> RISK = new HashMap<>();
    static {
        RISK.put("com.android.packageinstaller", "卸了可能无法安装 APK（系统安装界面没了），恢复也可能受影响");
        RISK.put("com.android.privatespace", "私密空间功能将不可用，里面的数据可能无法访问");
        RISK.put("com.miui.guardprovider", "系统安全相关组件，卸载可能影响安全检测/支付环境");
        RISK.put("com.mobiletools.systemhelper", "中国联通遥测/设备管理组件，卸载可能影响运营商注册、短信/激活（个案有流量变卡、卡不识别，恢复后正常）");
        RISK.put("com.xiaomi.registration", "中国电信 AutoRegistration 运营商注册组件，卸载可能影响运营商注册/短信/激活/找手机（个案有流量变卡、卡不识别，恢复后正常）");
        RISK.put("com.xiaomi.trustservice", "可信服务组件，可能影响支付/安全校验");
        RISK.put("com.miui.dmregservice", "中国移动 RegService 设备注册组件，卸载可能影响运营商注册/短信/激活/找手机（个案有流量变卡、卡不识别，恢复后正常）");
        RISK.put("com.xiaomi.dmregservice", "旧版误写包名（正确为 com.miui.dmregservice），收藏迁移会自动修正");
        RISK.put("com.qualcomm.qti.services.systemhelper", "高通系统辅助服务，卸载可能影响系统功能");
    }
    private static final String[][] PRESET = {
        {"广告隐私权", "com.android.adservices.api"},
        {"快应用服务框架", "com.miui.hybrid"},
        {"软件包安装程序", "com.android.packageinstaller"},
        {"生活黄页", "com.miui.yellowpage"},
        {"私密空间", "com.android.privatespace"},
        {"搜狗输入法小米版", "com.sohu.inputmethod.sogou.xiaomi"},
        {"搜索", "com.android.quicksearchbox"},
        {"系统安全组件", "com.miui.guardprovider"},
        {"系统质量监测", "com.miui.misightservice"},
        {"小米澎湃AI引擎", "com.xiaomi.aicr"},
        {"小米闻声", "com.miui.accessibility"},
        {"小游戏服务", "com.xiaomi.minigame"},
        {"悬浮球", "com.miui.touchassistant"},
        {"游戏服务", "com.xiaomi.gamecenter.sdk.service"},
        {"运营商服务", "com.xiaomi.registration"},
        {"智能应用助手", "com.miui.thirdappassistant"},
        {"Analytics", "com.miui.analytics"},
        {"Joyose", "com.xiaomi.joyose"},
        {"MiTrustService", "com.xiaomi.trustservice"},
        {"RegService", "com.miui.dmregservice"},
        {"System Helper Service", "com.qualcomm.qti.services.systemhelper"},
        {"SystemHelper", "com.mobiletools.systemhelper"},
    };
    // 遥测组件（按 Boss 截图分类）：组名 -> {显示名, 包名, 别名}
    private static final String[][][] TELEMETRY = {
        {{"中国联通"}, {"SystemHelper", "com.mobiletools.systemhelper", ""}},
        {{"中国电信"}, {"AutoRegistration", "com.xiaomi.registration", "运营商服务"}},
        {{"中国移动"}, {"RegService", "com.miui.dmregservice", ""}},
        {{"XiaoMi"}, {"MiSightService", "com.miui.misightservice", "系统质量监测"},
                      {"Analytics", "com.miui.analytics", ""}},
    };
    private static final String OLD_DMREG = "com.xiaomi.dmregservice";
    private static final String NEW_DMREG = "com.miui.dmregservice";
    // 包名校验：防导入的坏 JSON 把任意 shell 命令带进 root 执行
    private static final Pattern PKG_RE = Pattern.compile("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$");
    private static boolean validPkg(String p) { return p != null && p.length() <= 200 && PKG_RE.matcher(p).matches(); }

    private final LinkedHashMap<String, Fav> favs = new LinkedHashMap<>();
    private final List<AppInfo> allApps = new ArrayList<>();
    private final Set<String> checkedPkgs = new HashSet<>();
    // 包状态（pm list packages --user 0 系列，root 查；无 root 时 PackageManager 兜底）
    private final Set<String> installedPkgs = new HashSet<>();
    private final Set<String> disabledPkgs = new HashSet<>();
    private final Set<String> existsPkgs = new HashSet<>();
    // 双开空间（XSpace）状态，user id 以 pm list users 实测为准，-1=未检测到
    private final Set<String> xInstalledPkgs = new HashSet<>();
    private final Set<String> xDisabledPkgs = new HashSet<>();
    private final Set<String> xExistsPkgs = new HashSet<>();
    private volatile int xspaceUserId = -1;
    private volatile String xspaceName = "";
    private int allSpaceUser = 0; // 全部应用页当前查看的空间：0主空间 / xspaceUserId
    private volatile boolean statesLoaded = false;

    private TextView rootStatus, logView, favCount, allCount, progressText, spaceNote, bootStatus;
    private Button spaceMainBtn, spaceXBtn;
    private LinearLayout favList, allList, pageFav, pageAll, pageTel, telList, progressRow;
    private ProgressBar progressBar;
    private Button tabFav, tabTel, tabAll;
    private final List<Button> actionBtns = new ArrayList<>();
    private final List<Button> filterBtns = new ArrayList<>();
    private EditText searchBox;
    private int filterMode = 0; // 0全部 1系统 2用户 3已收藏 4已卸载/冻结
    private volatile int rootState = 0; // 0检测中 1已授权 2无root
    private volatile Process batchProc;
    private volatile boolean batchCancelled;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService iconExec = Executors.newSingleThreadExecutor();
    private final Map<String, Drawable> iconCache = Collections.synchronizedMap(new HashMap<>());
    private final List<String> pendingLogs = new ArrayList<>();
    private static final int REQ_EXPORT = 1, REQ_IMPORT = 2;
    private static final int LIST_CHUNK = 80; // 分批懒加载：全部匹配项都能看，滚动到底自动续载
    private final List<AppInfo> matchedApps = new ArrayList<>();
    private int shownCount = 0;
    private ScrollView mainScroll;

    // 调色板（跟随系统深色模式）
    private int C_BG, C_CARD, C_TEXT, C_SUB, C_META, C_BLUE, C_RED, C_GREEN, C_ON;
    private void initPalette() {
        boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        if (dark) {
            C_BG = 0xFF000000; C_CARD = 0xFF1C1C1E; C_TEXT = 0xFFFFFFFF;
            C_SUB = 0x99FFFFFF; C_META = 0x4DFFFFFF;
            C_BLUE = 0xFF0A84FF; C_RED = 0xFFFF453A; C_GREEN = 0xFF0A84FF; C_ON = 0xFF000000;
        } else {
            C_BG = 0xFFF2F2F7; C_CARD = 0xFFFFFFFF; C_TEXT = 0xFF000000;
            C_SUB = 0x99000000; C_META = 0x4D000000;
            C_BLUE = 0xFF007AFF; C_RED = 0xFFFF3B30; C_GREEN = 0xFF007AFF; C_ON = 0xFFFFFFFF;
        }
    }

    private int dp(float v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }
    private String now() { return new SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(new Date()); }
    private String nowFull() { return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date()); }

    // ---------- storage ----------
    private void loadFavsRaw() {
        favs.clear();
        SharedPreferences sp = getSharedPreferences("favs", MODE_PRIVATE);
        String json = sp.getString("list", null);
        if (json == null) {
            for (String[] p : PRESET) favs.put(p[1], makeFav(p[0], p[1]));
            saveFavs();
            return;
        }
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String pkg = o.optString("pkg", "");
                if (!validPkg(pkg) || favs.containsKey(pkg)) continue;
                String name = o.optString("name", pkg);
                favs.put(pkg, makeFav(name.isEmpty() ? pkg : name, pkg));
            }
            if (favs.isEmpty()) throw new Exception("清单为空或全部无效");
        } catch (Exception e) {
            // 坏数据不崩：备份原文，恢复预置
            sp.edit().putString("list_corrupt_backup", json).apply();
            favs.clear();
            for (String[] p : PRESET) favs.put(p[1], makeFav(p[0], p[1]));
            saveFavs();
            pendingLogs.add("收藏清单数据损坏，已备份原文并恢复预置22个（" + e.getMessage() + "）");
        }
    }
    /** v1.4 迁移：修正 RegService 旧包名 com.xiaomi.dmregservice -> com.miui.dmregservice（保序、去重、不丢收藏）；
        遥测5个默认加入收藏（仅首次升级补齐，之后用户移出不再强加）。 */
    private void loadFavs() {
        loadFavsRaw();
        boolean changed = false;
        if (favs.containsKey(OLD_DMREG)) {
            LinkedHashMap<String, Fav> fixed = new LinkedHashMap<>();
            for (Fav f : favs.values()) {
                if (OLD_DMREG.equals(f.pkg)) {
                    if (favs.containsKey(NEW_DMREG)) continue; // 已有正确条目，旧的丢弃去重
                    Fav nf = makeFav(f.name, NEW_DMREG);
                    fixed.put(NEW_DMREG, nf);
                    checkedPkgs.remove(OLD_DMREG);
                } else {
                    fixed.put(f.pkg, f);
                }
            }
            favs.clear(); favs.putAll(fixed);
            changed = true;
            pendingLogs.add("已修正 RegService 包名: " + OLD_DMREG + " -> " + NEW_DMREG + "（收藏迁移，数据保留）");
        }
        SharedPreferences sp = getSharedPreferences("favs", MODE_PRIVATE);
        if (!sp.getBoolean("v14_telemetry_added", false)) {
            int added = 0;
            for (String[][] group : TELEMETRY) {
                for (int i = 1; i < group.length; i++) {
                    String name = group[i][0], pkg = group[i][1];
                    if (!favs.containsKey(pkg)) { favs.put(pkg, makeFav(name, pkg)); added++; }
                }
            }
            sp.edit().putBoolean("v14_telemetry_added", true).apply();
            if (added > 0) {
                changed = true;
                pendingLogs.add("遥测组件5个已默认加入收藏清单（本次补齐 " + added + " 个）");
            }
        }
        if (changed) saveFavs();
    }
    private Fav makeFav(String n, String p) {
        Fav f = new Fav(n, p);
        if (RISK.containsKey(p)) { f.risky = true; f.riskNote = RISK.get(p); }
        return f;
    }
    private void saveFavs() {
        try {
            JSONArray arr = new JSONArray();
            for (Fav f : favs.values()) arr.put(new JSONObject().put("name", f.name).put("pkg", f.pkg));
            getSharedPreferences("favs", MODE_PRIVATE).edit().putString("list", arr.toString()).commit();
        } catch (Exception ignored) {}
    }
    private String exportJson() {
        try {
            JSONArray arr = new JSONArray();
            for (Fav f : favs.values()) arr.put(new JSONObject().put("name", f.name).put("pkg", f.pkg));
            return arr.toString(2);
        } catch (Exception e) { return "[]"; }
    }
    /** 返回 {新增, 跳过}；坏条目逐条跳过不整批失败。支持 JSON 数组 / {"favs":[...]} / 每行一个包名 */
    private int[] importJson(String text) {
        int added = 0, skipped = 0;
        if (text == null || text.trim().isEmpty()) return new int[]{0, 0};
        String t = text.trim();
        List<String[]> entries = new ArrayList<>();
        try {
            JSONArray arr;
            if (t.startsWith("{")) {
                JSONObject o = new JSONObject(t);
                arr = o.optJSONArray("favs");
                if (arr == null) arr = o.optJSONArray("list");
                if (arr == null) throw new Exception("对象里没有 favs/list 数组");
            } else if (t.startsWith("[")) {
                arr = new JSONArray(t);
            } else {
                arr = null;
                for (String line : t.split("\\s+")) if (!line.isEmpty()) entries.add(new String[]{line, line});
            }
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    Object it = arr.opt(i);
                    if (it instanceof JSONObject) {
                        JSONObject o = (JSONObject) it;
                        entries.add(new String[]{o.optString("name", ""), o.optString("pkg", "")});
                    } else if (it instanceof String) {
                        entries.add(new String[]{(String) it, (String) it});
                    } else skipped++;
                }
            }
        } catch (Exception e) {
            log("导入解析失败: " + e.getMessage());
            return new int[]{-1, 0};
        }
        for (String[] e : entries) {
            String pkg = e[1] == null ? "" : e[1].trim();
            if (OLD_DMREG.equals(pkg)) pkg = NEW_DMREG; // 旧导出文件包名修正
            if (!validPkg(pkg) || favs.containsKey(pkg)) { skipped++; continue; }
            String name = e[0] == null || e[0].trim().isEmpty() ? pkg : e[0].trim();
            favs.put(pkg, makeFav(name, pkg));
            added++;
        }
        if (added > 0) { saveFavs(); rebuildFavList(); rebuildAllList(); }
        return new int[]{added, skipped};
    }
    /** 卸载/冻结前自动备份收藏清单到应用外部目录 + 本地槽位 */
    private void autoBackupFavs() {
        String json = exportJson();
        getSharedPreferences("favs", MODE_PRIVATE).edit()
                .putString("last_backup", json).putString("last_backup_time", nowFull()).apply();
        try {
            File dir = getExternalFilesDir(null);
            if (dir != null) {
                String fn = "favs-backup-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(new Date()) + ".json";
                File f = new File(dir, fn);
                try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(f), "UTF-8")) { w.write(json); }
                log("已自动备份收藏清单: " + f.getAbsolutePath());
            }
        } catch (Exception e) { log("自动备份到文件失败（本地槽位已存）: " + e.getMessage()); }
    }
    // ---------- 操作历史 ----------
    private void addHistory(String op, String name, String pkg, boolean ok, String detail) {
        try {
            SharedPreferences sp = getSharedPreferences("history", MODE_PRIVATE);
            JSONArray arr;
            try { arr = new JSONArray(sp.getString("list", "[]")); } catch (Exception e) { arr = new JSONArray(); }
            arr.put(new JSONObject().put("t", nowFull()).put("op", op).put("name", name)
                    .put("pkg", pkg).put("ok", ok).put("detail", detail == null ? "" : detail));
            while (arr.length() > 200) arr.remove(0);
            sp.edit().putString("list", arr.toString()).apply();
        } catch (Exception ignored) {}
    }
    private void showHistory() {
        StringBuilder sb = new StringBuilder();
        try {
            JSONArray arr = new JSONArray(getSharedPreferences("history", MODE_PRIVATE).getString("list", "[]"));
            if (arr.length() == 0) sb.append("暂无操作记录");
            for (int i = arr.length() - 1; i >= 0; i--) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                sb.append(o.optString("t")).append("  ").append(o.optBoolean("ok") ? "✓" : "✗")
                  .append(" ").append(o.optString("op")).append(" ").append(o.optString("name"))
                  .append("\n    ").append(o.optString("pkg"));
                String d = o.optString("detail");
                if (!d.isEmpty()) sb.append(" → ").append(d);
                sb.append("\n");
            }
        } catch (Exception e) { sb.append("读取失败: ").append(e.getMessage()); }
        ScrollView sv = new ScrollView(this);
        TextView tv = tv(sb.toString(), 12, C_TEXT, false);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setPadding(dp(16), dp(8), dp(16), dp(8));
        sv.addView(tv);
        new AlertDialog.Builder(this).setTitle("操作历史（最近200条）").setView(sv)
                .setNegativeButton("关闭", null)
                .setNeutralButton("清空历史", (d, w) -> {
                    getSharedPreferences("history", MODE_PRIVATE).edit().remove("list").apply();
                    toast("历史已清空");
                }).show();
    }

    // ---------- UI ----------
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        initPalette();
        loadFavs();

        ScrollView scroll = new ScrollView(this);
        mainScroll = scroll;
        scroll.setBackgroundColor(C_BG);
        scroll.getViewTreeObserver().addOnScrollChangedListener(() -> {
            if (pageAll == null || pageAll.getVisibility() != View.VISIBLE) return;
            View child = mainScroll.getChildAt(0);
            if (child == null) return;
            int bottom = child.getHeight() - mainScroll.getHeight() - mainScroll.getScrollY();
            if (bottom < dp(600)) renderMoreApps();
        });
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(24));
        scroll.addView(root);

        root.addView(tv("澎湃4 精简工具", 24, C_TEXT, true));
        TextView sub = tv("v1.4 · root 卸载系统软件。单个应用可直接卸载/恢复/冻结，不必先收藏；收藏清单一键卸载（系统更新后重跑）；「遥测组件」页按联通/电信/移动/XiaoMi 分组清理；支持双开空间（XSpace）。卸载只对所选空间生效，可恢复。", 14, C_SUB, false);
        sub.setPadding(0, dp(4), 0, dp(12));
        root.addView(sub);

        LinearLayout card = card();
        LinearLayout rootRow = new LinearLayout(this);
        rootRow.setOrientation(LinearLayout.HORIZONTAL);
        rootRow.setGravity(Gravity.CENTER_VERTICAL);
        rootStatus = tv("正在请求 root…", 16, C_TEXT, true);
        rootStatus.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        rootRow.addView(rootStatus);
        TextView recheck = tv("重新检测", 14, C_BLUE, true);
        recheck.setPadding(dp(12), dp(8), dp(4), dp(8));
        recheck.setOnClickListener(v -> requestRoot());
        rootRow.addView(recheck);
        card.addView(rootRow);
        TextView hint = tv("KernelSU：首次运行会弹出授权，请点允许；若没弹窗或被拒，打开 KernelSU 管理器 → 超级用户 → 给「澎湃4 精简工具」授予 root，再点「重新检测」。", 12, C_SUB, false);
        hint.setPadding(0, dp(4), 0, 0);
        card.addView(hint);
        root.addView(card);

        // 进度行（批量操作时显示）
        progressRow = new LinearLayout(this);
        progressRow.setOrientation(LinearLayout.VERTICAL);
        progressRow.setPadding(0, dp(12), 0, 0);
        progressRow.setVisibility(View.GONE);
        progressText = tv("", 14, C_TEXT, true);
        progressRow.addView(progressText);
        LinearLayout pRow = new LinearLayout(this);
        pRow.setOrientation(LinearLayout.HORIZONTAL);
        pRow.setGravity(Gravity.CENTER_VERTICAL);
        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        pRow.addView(progressBar);
        TextView cancel = tv("取消", 14, C_RED, true);
        cancel.setPadding(dp(16), dp(8), dp(4), dp(8));
        cancel.setOnClickListener(v -> {
            batchCancelled = true;
            Process p = batchProc;
            if (p != null) p.destroy();
            log("已请求取消批量操作");
        });
        pRow.addView(cancel);
        progressRow.addView(pRow);
        root.addView(progressRow);

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackground(rounded(C_CARD, 14));
        tabs.setPadding(dp(4), dp(4), dp(4), dp(4));
        LinearLayout.LayoutParams tabsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tabsLp.topMargin = dp(16); tabsLp.bottomMargin = dp(8);
        tabs.setLayoutParams(tabsLp);
        tabFav = tabBtn("收藏清单", true);
        tabTel = tabBtn("遥测组件", false);
        tabAll = tabBtn("全部应用", false);
        tabFav.setOnClickListener(v -> showPage(0));
        tabTel.setOnClickListener(v -> showPage(1));
        tabAll.setOnClickListener(v -> showPage(2));
        tabs.addView(tabFav); tabs.addView(tabTel); tabs.addView(tabAll);
        root.addView(tabs);

        pageFav = new LinearLayout(this); pageFav.setOrientation(LinearLayout.VERTICAL);
        pageTel = new LinearLayout(this); pageTel.setOrientation(LinearLayout.VERTICAL);
        pageTel.setVisibility(View.GONE);
        pageAll = new LinearLayout(this); pageAll.setOrientation(LinearLayout.VERTICAL);
        pageAll.setVisibility(View.GONE);
        root.addView(pageFav); root.addView(pageTel); root.addView(pageAll);
        buildFavPage(); buildTelPage(); buildAllPage();

        LinearLayout logHead = new LinearLayout(this);
        logHead.setOrientation(LinearLayout.HORIZONTAL);
        logHead.setGravity(Gravity.CENTER_VERTICAL);
        logHead.setPadding(0, dp(20), 0, dp(8));
        TextView logTitle = tv("执行日志", 16, C_TEXT, true);
        logTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        logHead.addView(logTitle);
        TextView hist = tv("操作历史", 14, C_BLUE, false);
        hist.setPadding(dp(8), dp(8), dp(8), dp(8));
        hist.setOnClickListener(v -> showHistory());
        logHead.addView(hist);
        TextView copyLog = tv("复制", 14, C_BLUE, false);
        copyLog.setPadding(dp(8), dp(8), dp(8), dp(8));
        copyLog.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("log", logView.getText().toString()));
            toast("日志已复制");
        });
        logHead.addView(copyLog);
        TextView clearLog = tv("清空", 14, C_BLUE, false);
        clearLog.setPadding(dp(8), dp(8), dp(4), dp(8));
        clearLog.setOnClickListener(v -> logView.setText("（暂无）"));
        logHead.addView(clearLog);
        root.addView(logHead);
        LinearLayout logCard = card();
        logView = tv("（暂无）", 12, C_SUB, false);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextIsSelectable(true);
        logCard.addView(logView);
        root.addView(logCard);

        setContentView(scroll);
        for (String s : pendingLogs) log(s);
        pendingLogs.clear();
        requestRoot();
        loadAllApps();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        iconExec.shutdownNow();
        Process p = batchProc;
        if (p != null) p.destroy();
    }

    private Button tabBtn(String s, boolean selected) {
        Button btn = new Button(this);
        btn.setText(s); btn.setTextSize(15);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1);
        lp.setMargins(dp(2), 0, dp(2), 0);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setLayoutParams(lp);
        styleTab(btn, selected);
        return btn;
    }
    private void styleTab(Button btn, boolean selected) {
        btn.setBackground(rounded(selected ? C_TEXT : C_CARD, 12));
        btn.setTextColor(selected ? C_ON : C_TEXT);
    }
    private void showPage(int page) { // 0收藏 1遥测 2全部
        pageFav.setVisibility(page == 0 ? View.VISIBLE : View.GONE);
        pageTel.setVisibility(page == 1 ? View.VISIBLE : View.GONE);
        pageAll.setVisibility(page == 2 ? View.VISIBLE : View.GONE);
        styleTab(tabFav, page == 0); styleTab(tabTel, page == 1); styleTab(tabAll, page == 2);
    }

    private void buildFavPage() {
        favCount = tv("", 14, C_SUB, false);
        pageFav.addView(favCount);

        Button btnOneKey = bigBtn("一键卸载全部已安装收藏项", C_RED, Color.WHITE);
        ((LinearLayout.LayoutParams) btnOneKey.getLayoutParams()).topMargin = dp(8);
        btnOneKey.setOnClickListener(v -> confirmJobs(favJobs(0), Op.UNINSTALL, "一键卸载", true));
        pageFav.addView(btnOneKey); actionBtns.add(btnOneKey);

        Button btnOneKeyRestore = bigBtn("一键恢复全部已卸载收藏项", C_CARD, C_BLUE);
        ((LinearLayout.LayoutParams) btnOneKeyRestore.getLayoutParams()).topMargin = dp(12);
        btnOneKeyRestore.setOnClickListener(v -> confirmJobs(favJobs(0), Op.RESTORE, "一键恢复", true));
        pageFav.addView(btnOneKeyRestore); actionBtns.add(btnOneKeyRestore);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, dp(4));
        CheckBox all = new CheckBox(this);
        all.setText("全选"); all.setTextSize(16); all.setTextColor(C_TEXT);
        all.setOnCheckedChangeListener((v, c) -> {
            checkedPkgs.clear();
            if (c) checkedPkgs.addAll(favs.keySet());
            for (Fav f : favs.values()) if (f.cb != null) f.cb.setChecked(c);
        });
        row.addView(all);
        TextView refresh = tv("刷新状态", 14, C_BLUE, false);
        refresh.setPadding(dp(12), dp(8), dp(8), dp(8));
        refresh.setOnClickListener(v -> { toast("刷新中…"); refreshStatesAsync(() -> { rebuildFavList(); rebuildAllList(); }); });
        row.addView(refresh);
        TextView io = tv("导入 / 导出", 14, C_BLUE, false);
        io.setGravity(Gravity.END);
        io.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        io.setPadding(dp(8), dp(8), dp(4), dp(8));
        io.setOnClickListener(v -> showIoDialog());
        row.addView(io);
        pageFav.addView(row);

        favList = new LinearLayout(this); favList.setOrientation(LinearLayout.VERTICAL);
        pageFav.addView(favList);
        rebuildFavList();

        Button btnUninstall = bigBtn("卸载勾选项", C_RED, Color.WHITE);
        ((LinearLayout.LayoutParams) btnUninstall.getLayoutParams()).topMargin = dp(16);
        btnUninstall.setOnClickListener(v -> confirmJobs(checkedJobs(), Op.UNINSTALL, "卸载勾选项", true));
        pageFav.addView(btnUninstall); actionBtns.add(btnUninstall);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setPadding(0, dp(12), 0, 0);
        Button btnDisable = halfBtn("冻结勾选项", C_CARD, C_TEXT);
        btnDisable.setOnClickListener(v -> confirmJobs(checkedJobs(), Op.DISABLE, "冻结勾选项", true));
        row2.addView(btnDisable); actionBtns.add(btnDisable);
        Button btnEnable = halfBtn("解冻勾选项", C_CARD, C_TEXT);
        btnEnable.setOnClickListener(v -> confirmJobs(checkedJobs(), Op.ENABLE, "解冻勾选项", true));
        row2.addView(btnEnable); actionBtns.add(btnEnable);
        pageFav.addView(row2);

        Button btnRestore = bigBtn("恢复勾选项", C_CARD, C_BLUE);
        ((LinearLayout.LayoutParams) btnRestore.getLayoutParams()).topMargin = dp(12);
        btnRestore.setOnClickListener(v -> confirmJobs(checkedJobs(), Op.RESTORE, "恢复勾选项", true));
        pageFav.addView(btnRestore); actionBtns.add(btnRestore);

        buildBootCard();
        TextView tip = tv("冻结 = pm disable-user，不卸载、图标消失、随时解冻，比卸载更温和；拿不准的先冻结试几天。", 12, C_META, false);
        tip.setPadding(0, dp(12), 0, 0);
        pageFav.addView(tip);
    }

    private List<Job> favJobs(int user) {
        List<Job> sel = new ArrayList<>();
        for (Fav f : favs.values()) sel.add(new Job(f, user));
        return sel;
    }
    private List<Job> checkedJobs() {
        List<Job> sel = new ArrayList<>();
        for (Fav f : favs.values()) if (checkedPkgs.contains(f.pkg)) sel.add(new Job(f, 0));
        return sel;
    }

    private Set<String> instSet(int user) { return user == 0 ? installedPkgs : xInstalledPkgs; }
    private Set<String> disSet(int user) { return user == 0 ? disabledPkgs : xDisabledPkgs; }
    private Set<String> exSet(int user) { return user == 0 ? existsPkgs : xExistsPkgs; }
    private String statusText(String pkg) { return statusText(pkg, 0); }
    private String statusText(String pkg, int user) {
        if (!statesLoaded) return "状态检测中…";
        if (disSet(user).contains(pkg)) return "已冻结";
        if (instSet(user).contains(pkg)) return "已安装";
        if (exSet(user).contains(pkg)) return "已卸载（可恢复）";
        return user == 0 ? "不存在（系统里没有此包）" : "双开空间里没有此包";
    }
    private int statusColor(String pkg) { return statusColor(pkg, 0); }
    private int statusColor(String pkg, int user) {
        if (!statesLoaded) return C_META;
        if (disSet(user).contains(pkg)) return C_BLUE;
        if (instSet(user).contains(pkg)) return C_TEXT;
        return C_META;
    }

    /** 单行操作按钮（小胶囊）：不用收藏、不必勾选，点单个应用直接操作 */
    private Button actionPill(String text, int fg) {
        Button b = new Button(this);
        b.setText(text); b.setTextSize(14); b.setTextColor(fg);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(rounded(C_BG, 10));
        b.setPadding(dp(14), 0, dp(14), 0);
        b.setMinWidth(0); b.setMinimumWidth(0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        lp.setMargins(0, 0, dp(8), 0);
        b.setLayoutParams(lp);
        return b;
    }
    /** 按状态生成单行操作按钮行：卸载/恢复 + 冻结/解冻（+可选双开入口） */
    private LinearLayout singleActionRow(String name, String pkg, int user, boolean withXspaceEntry) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(52), dp(10), 0, 0);
        wrap.addView(row);
        Fav f = makeFav(name, pkg);
        boolean inst = instSet(user).contains(pkg);
        boolean dis = disSet(user).contains(pkg);
        boolean ex = exSet(user).contains(pkg);
        if (!statesLoaded) {
            TextView t = tv("状态检测中…", 12, C_META, false);
            row.addView(t);
            return wrap;
        }
        if (inst && !dis) {
            Button un = actionPill("卸载", C_RED);
            un.setOnClickListener(v -> confirmJobs(singleJob(f, user), Op.UNINSTALL, "卸载单个应用", false));
            Button fr = actionPill(user != 0 ? "冻结（推荐）" : "冻结", user != 0 ? C_BLUE : C_TEXT);
            fr.setOnClickListener(v -> confirmJobs(singleJob(f, user), Op.DISABLE, "冻结单个应用", false));
            // 双开空间卸载重启会被系统同步装回来，冻结优先
            if (user != 0) { row.addView(fr); row.addView(un); }
            else { row.addView(un); row.addView(fr); }
        } else if (dis) {
            Button en = actionPill("解冻", C_BLUE);
            en.setOnClickListener(v -> confirmJobs(singleJob(f, user), Op.ENABLE, "解冻单个应用", false));
            row.addView(en);
            Button un = actionPill("卸载", C_RED);
            un.setOnClickListener(v -> confirmJobs(singleJob(f, user), Op.UNINSTALL, "卸载单个应用", false));
            row.addView(un);
        } else if (ex) {
            Button re = actionPill("恢复", C_BLUE);
            re.setOnClickListener(v -> confirmJobs(singleJob(f, user), Op.RESTORE, "恢复单个应用", false));
            row.addView(re);
        } else {
            TextView t = tv(user == 0 ? "系统里没有此包，无可操作" : "双开空间里没有此包", 12, C_META, false);
            row.addView(t);
        }
        if (withXspaceEntry && xspaceUserId > 0 && user == 0) {
            Button xb = actionPill("双开空间…", C_BLUE);
            xb.setOnClickListener(v -> showXspaceSingleDialog(name, pkg));
            row.addView(xb);
        }
        if (user != 0 && inst && !dis) {
            TextView note = tv("双开卸载重启后会被系统同步装回来，建议冻结（禁用状态重启保留）", 12, C_RED, false);
            note.setPadding(dp(52), dp(6), 0, 0);
            wrap.addView(note);
        }
        return wrap;
    }
    private List<Job> singleJob(Fav f, int user) {
        List<Job> l = new ArrayList<>(); l.add(new Job(f, user)); return l;
    }
    /** 收藏行点「双开空间…」：对双开空间同名包单独操作 */
    private void showXspaceSingleDialog(String name, String pkg) {
        int xu = xspaceUserId;
        if (xu <= 0) { toast("未检测到双开空间"); return; }
        Fav f = makeFav(name, pkg);
        List<String> labels = new ArrayList<>();
        List<Op> ops = new ArrayList<>();
        boolean inst = xInstalledPkgs.contains(pkg), dis = xDisabledPkgs.contains(pkg), ex = xExistsPkgs.contains(pkg);
        if (inst && !dis) { labels.add("冻结（双开空间，推荐）"); ops.add(Op.DISABLE); labels.add("卸载（双开空间，重启会回来）"); ops.add(Op.UNINSTALL); }
        else if (dis) { labels.add("解冻（双开空间）"); ops.add(Op.ENABLE); labels.add("卸载（双开空间）"); ops.add(Op.UNINSTALL); }
        else if (ex) { labels.add("恢复（双开空间）"); ops.add(Op.RESTORE); }
        if (ops.isEmpty()) {
            new AlertDialog.Builder(this).setTitle(name + " · 双开空间")
                    .setMessage(pkg + "\n\n双开空间（user " + xu + "）里没有这个包，无可操作。双开应用需先在系统里把应用加入双开。")
                    .setPositiveButton("知道了", null).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle(name + " · 双开空间（user " + xu + "）")
                .setMessage("当前状态：" + statusText(pkg, xu) + "\n\n双开空间卸载重启后会被系统同步装回来（如 Analytics），建议冻结：禁用状态通常重启保留。")
                .setItems(labels.toArray(new String[0]), (d, w) ->
                        confirmJobs(singleJob(f, xu), ops.get(w), labels.get(w), false))
                .setNegativeButton("取消", null).show();
    }

    private void rebuildFavList() {
        rebuildTelemetryList();
        if (favList == null) return;
        favList.removeAllViews();
        int inst = 0, dis = 0, un = 0;
        for (Fav f : favs.values()) {
            if (disabledPkgs.contains(f.pkg)) dis++;
            else if (installedPkgs.contains(f.pkg)) inst++;
            else un++;
        }
        favCount.setText("共 " + favs.size() + " 个 · 已安装 " + inst + " · 已冻结 " + dis + " · 已卸载 " + un
                + (xspaceUserId > 0 ? " · 双开空间 user " + xspaceUserId + " 已检测到" : "") + "\n每行可直接卸载/恢复，长按移出收藏");
        for (final Fav f : favs.values()) {
            LinearLayout c = card();
            ((LinearLayout.LayoutParams) c.getLayoutParams()).topMargin = dp(12);
            LinearLayout h = new LinearLayout(this);
            h.setOrientation(LinearLayout.HORIZONTAL); h.setGravity(Gravity.CENTER_VERTICAL);
            h.addView(iconView(f.pkg));
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            texts.addView(tv(f.name + (f.risky ? "  ⚠ 高风险" : ""), 16, f.risky ? C_RED : C_TEXT, true));
            texts.addView(tv(f.pkg, 12, C_META, false));
            if (f.risky) {
                TextView rn = tv(f.riskNote, 12, C_RED, false);
                rn.setPadding(0, dp(2), 0, 0); texts.addView(rn);
            }
            f.status = tv(statusText(f.pkg), 12, statusColor(f.pkg), false);
            f.status.setPadding(0, dp(2), 0, 0);
            texts.addView(f.status);
            h.addView(texts);
            f.cb = new CheckBox(this);
            f.cb.setChecked(checkedPkgs.contains(f.pkg));
            f.cb.setOnCheckedChangeListener((v, ch) -> {
                if (ch) checkedPkgs.add(f.pkg); else checkedPkgs.remove(f.pkg);
            });
            h.addView(f.cb);
            c.addView(h);
            c.addView(singleActionRow(f.name, f.pkg, 0, true));
            c.setOnClickListener(v -> f.cb.setChecked(!f.cb.isChecked()));
            c.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this).setTitle("移出收藏清单")
                        .setMessage("把「" + f.name + "」(" + f.pkg + ") 移出收藏清单？不会卸载它。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("移出", (d, w) -> {
                            favs.remove(f.pkg); checkedPkgs.remove(f.pkg);
                            saveFavs(); rebuildFavList(); rebuildAllList();
                        }).show();
                return true;
            });
            favList.addView(c);
        }
    }

    private ImageView iconView(String pkg) {
        ImageView iv = new ImageView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(40), dp(40));
        lp.setMargins(0, 0, dp(12), 0);
        iv.setLayoutParams(lp);
        iv.setTag(pkg);
        Drawable cached = iconCache.get(pkg);
        if (cached != null) { iv.setImageDrawable(cached); return iv; }
        iv.setImageDrawable(getPackageManager().getDefaultActivityIcon());
        iconExec.execute(() -> {
            try {
                Drawable d = getPackageManager().getApplicationIcon(pkg);
                iconCache.put(pkg, d);
                ui.post(() -> { if (pkg.equals(iv.getTag())) iv.setImageDrawable(d); });
            } catch (Exception ignored) {}
        });
        return iv;
    }

    private void styleSpaceBtns() {
        if (spaceMainBtn == null) return;
        boolean x = allSpaceUser != 0;
        styleTab(spaceMainBtn, !x);
        styleTab(spaceXBtn, x);
        spaceXBtn.setText(xspaceUserId > 0 ? "双开空间 (user " + xspaceUserId + ")" : "双开空间（未检测到）");
        spaceXBtn.setTextColor(x ? C_ON : (xspaceUserId > 0 ? C_TEXT : C_META));
        if (spaceNote != null) {
            spaceNote.setText(xspaceUserId > 0
                    ? "已检测到双开空间" + (xspaceName.isEmpty() ? "" : "「" + xspaceName + "」") + " user " + xspaceUserId
                      + "：切到双开空间可单独卸载/恢复双开里的应用，不影响主空间。"
                    : "未检测到双开空间（XSpace）：系统里没有双开用户，或还没开启应用双开。开启后点收藏页「刷新状态」再看。");
        }
    }

    // ---------- 遥测组件页 ----------
    private void buildTelPage() {
        TextView intro = tv("运营商与小米的遥测/注册组件，按来源分组。组内可一键卸载/冻结/恢复（确认框可勾选同时处理双开空间）；每行可单独操作，主空间与双开空间状态都显示。运营商三件套为高风险：个案有卸载后流量变卡、电信卡不识别，恢复后正常，建议逐个处理、重启验证。", 12, C_SUB, false);
        intro.setPadding(dp(4), dp(4), dp(4), dp(4));
        pageTel.addView(intro);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(4), 0, 0);
        Button refresh = halfBtn("刷新状态", C_CARD, C_BLUE);
        refresh.setOnClickListener(v -> { toast("刷新中…"); refreshStatesAsync(() -> { rebuildFavList(); rebuildAllList(); }); });
        row.addView(refresh);
        Button toFav = halfBtn("去收藏清单一键处理", C_CARD, C_TEXT);
        toFav.setOnClickListener(v -> showPage(0));
        row.addView(toFav);
        pageTel.addView(row);
        telList = new LinearLayout(this); telList.setOrientation(LinearLayout.VERTICAL);
        pageTel.addView(telList);
        rebuildTelemetryList();
    }
    private List<Job> telemetryJobs(String[][] group) {
        List<Job> sel = new ArrayList<>();
        for (int i = 1; i < group.length; i++) sel.add(new Job(makeFav(group[i][0], group[i][1]), 0));
        return sel;
    }
    private void rebuildTelemetryList() {
        if (telList == null) return;
        telList.removeAllViews();
        for (final String[][] group : TELEMETRY) {
            String groupName = group[0][0];
            LinearLayout c = card();
            ((LinearLayout.LayoutParams) c.getLayoutParams()).topMargin = dp(12);
            LinearLayout head = new LinearLayout(this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView gt = tv(groupName, 16, C_TEXT, true);
            gt.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            head.addView(gt);
            int inst = 0;
            for (int i = 1; i < group.length; i++) if (installedPkgs.contains(group[i][1]) && !disabledPkgs.contains(group[i][1])) inst++;
            head.addView(tv((group.length - 1) + " 个 · 主空间已安装 " + inst, 12, C_META, false));
            c.addView(head);
            // 组内一键操作
            LinearLayout grow = new LinearLayout(this);
            grow.setOrientation(LinearLayout.HORIZONTAL);
            grow.setPadding(0, dp(10), 0, 0);
            Button gUn = halfBtn("组内卸载", C_BG, C_RED);
            gUn.setOnClickListener(v -> confirmJobs(telemetryJobs(group), Op.UNINSTALL, groupName + " · 组内卸载", true));
            grow.addView(gUn);
            Button gFr = halfBtn("组内冻结", C_BG, C_TEXT);
            gFr.setOnClickListener(v -> confirmJobs(telemetryJobs(group), Op.DISABLE, groupName + " · 组内冻结", true));
            grow.addView(gFr);
            Button gRe = halfBtn("组内恢复", C_BG, C_BLUE);
            gRe.setOnClickListener(v -> confirmJobs(telemetryJobs(group), Op.RESTORE, groupName + " · 组内恢复", true));
            grow.addView(gRe);
            c.addView(grow);
            for (int i = 1; i < group.length; i++) {
                String name = group[i][0], pkg = group[i][1], alias = group[i][2];
                Fav f = makeFav(name, pkg);
                LinearLayout item = new LinearLayout(this);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setPadding(0, dp(14), 0, 0);
                LinearLayout h = new LinearLayout(this);
                h.setOrientation(LinearLayout.HORIZONTAL); h.setGravity(Gravity.CENTER_VERTICAL);
                h.addView(iconView(pkg));
                LinearLayout texts = new LinearLayout(this);
                texts.setOrientation(LinearLayout.VERTICAL);
                texts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                texts.addView(tv(name + (alias.isEmpty() ? "" : "（" + alias + "）") + (f.risky ? "  ⚠ 高风险" : ""),
                        16, f.risky ? C_RED : C_TEXT, true));
                texts.addView(tv(pkg, 12, C_META, false));
                if (f.risky) {
                    TextView rn = tv(f.riskNote, 12, C_RED, false);
                    rn.setPadding(0, dp(2), 0, 0); texts.addView(rn);
                }
                TextView st = tv("主空间 · " + statusText(pkg, 0)
                        + "\nXSpace · " + (xspaceUserId > 0 ? statusText(pkg, xspaceUserId) : "未检测到双开空间"),
                        12, C_SUB, false);
                st.setPadding(0, dp(2), 0, 0);
                texts.addView(st);
                h.addView(texts);
                boolean inFav = favs.containsKey(pkg);
                Button favBtn = actionPill(inFav ? "已收藏" : "＋收藏", inFav ? C_META : C_BLUE);
                favBtn.setOnClickListener(v -> {
                    if (favs.containsKey(pkg)) { favs.remove(pkg); checkedPkgs.remove(pkg); toast("已移出收藏: " + name); }
                    else { favs.put(pkg, makeFav(name, pkg)); toast("已加入收藏: " + name); }
                    saveFavs(); rebuildFavList(); rebuildAllList();
                });
                h.addView(favBtn);
                item.addView(h);
                TextView lab1 = tv("主空间操作", 12, C_META, true);
                lab1.setPadding(dp(52), dp(8), 0, 0);
                item.addView(lab1);
                item.addView(singleActionRow(name, pkg, 0, false));
                if (xspaceUserId > 0) {
                    TextView lab2 = tv("双开空间操作（user " + xspaceUserId + "）", 12, C_META, true);
                    lab2.setPadding(dp(52), dp(8), 0, 0);
                    item.addView(lab2);
                    item.addView(singleActionRow(name, pkg, xspaceUserId, false));
                }
                c.addView(item);
            }
            telList.addView(c);
        }
    }

    private void buildAllPage() {
        // 空间切换：主空间 / 双开空间（XSpace，user 以实测为准）
        LinearLayout spaceRow = new LinearLayout(this);
        spaceRow.setOrientation(LinearLayout.HORIZONTAL);
        spaceRow.setBackground(rounded(C_CARD, 14));
        spaceRow.setPadding(dp(4), dp(4), dp(4), dp(4));
        spaceMainBtn = tabBtn("主空间", true);
        spaceXBtn = tabBtn("双开空间", false);
        spaceMainBtn.setOnClickListener(v -> { allSpaceUser = 0; styleSpaceBtns(); rebuildAllList(); });
        spaceXBtn.setOnClickListener(v -> {
            if (xspaceUserId <= 0) { toast("未检测到双开空间（XSpace）"); return; }
            allSpaceUser = xspaceUserId; styleSpaceBtns(); rebuildAllList();
        });
        spaceRow.addView(spaceMainBtn); spaceRow.addView(spaceXBtn);
        pageAll.addView(spaceRow);
        spaceNote = tv("双开空间检测中…", 12, C_META, false);
        spaceNote.setPadding(dp(4), dp(6), 0, dp(8));
        pageAll.addView(spaceNote);
        styleSpaceBtns();

        searchBox = new EditText(this);
        searchBox.setHint("搜索应用名称或包名");
        searchBox.setTextSize(15);
        searchBox.setTextColor(C_TEXT);
        searchBox.setHintTextColor(C_META);
        searchBox.setBackground(rounded(C_CARD, 12));
        searchBox.setPadding(dp(12), dp(10), dp(12), dp(10));
        searchBox.setSingleLine(true);
        final Runnable[] pending = new Runnable[1];
        searchBox.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                if (pending[0] != null) ui.removeCallbacks(pending[0]);
                pending[0] = () -> rebuildAllList();
                ui.postDelayed(pending[0], 200); // 防抖，避免每敲一字重建几百个卡片
            }
            public void afterTextChanged(Editable s) {}
        });
        pageAll.addView(searchBox);

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(0, dp(10), 0, dp(2));
        String[] names = {"全部", "系统", "用户", "已收藏", "已卸载/冻结"};
        for (int i = 0; i < names.length; i++) {
            final int mode = i;
            Button chip = new Button(this);
            chip.setText(names[i]); chip.setTextSize(13);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
            lp.setMargins(0, 0, dp(8), 0);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> { filterMode = mode; styleChips(); rebuildAllList(); });
            filterBtns.add(chip);
            chips.addView(chip);
        }
        hsv.addView(chips);
        pageAll.addView(hsv);
        styleChips();

        allCount = tv("正在加载应用列表…", 14, C_SUB, false);
        allCount.setPadding(0, dp(8), 0, dp(4));
        pageAll.addView(allCount);
        allList = new LinearLayout(this); allList.setOrientation(LinearLayout.VERTICAL);
        pageAll.addView(allList);
    }
    private void styleChips() {
        for (int i = 0; i < filterBtns.size(); i++) {
            Button b = filterBtns.get(i);
            boolean sel = i == filterMode;
            b.setBackground(rounded(sel ? C_TEXT : C_CARD, 18));
            b.setTextColor(sel ? C_ON : C_TEXT);
        }
    }

    private void loadAllApps() {
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            List<ApplicationInfo> apps = pm.getInstalledApplications(PackageManager.MATCH_UNINSTALLED_PACKAGES);
            List<AppInfo> list = new ArrayList<>();
            for (ApplicationInfo ai : apps) {
                AppInfo a = new AppInfo();
                a.pkg = ai.packageName;
                a.name = String.valueOf(pm.getApplicationLabel(ai));
                a.system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                        || (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
                list.add(a);
            }
            Collections.sort(list, (x, y) -> {
                if (x.system != y.system) return x.system ? -1 : 1;
                return x.name.compareToIgnoreCase(y.name);
            });
            ui.post(() -> { allApps.clear(); allApps.addAll(list); rebuildAllList(); });
            refreshStatesAsync(() -> { rebuildFavList(); rebuildAllList(); });
        }).start();
    }

    /** 用 root 的 pm list 查准确状态（含双开空间检测）；无 root 时 PackageManager 兜底 */
    private void refreshStatesAsync(Runnable done) {
        new Thread(() -> {
            Set<String> inst = new HashSet<>(), dis = new HashSet<>(), ex = new HashSet<>();
            Set<String> xInst = new HashSet<>(), xDis = new HashSet<>(), xEx = new HashSet<>();
            boolean ok = false;
            if (rootState == 1) {
                // 先检测双开空间用户（pm list users 实测，不写死 999）
                String users = runSu("pm list users", 20);
                int foundId = -1; String foundName = "";
                java.util.regex.Matcher m = Pattern.compile("UserInfo\\{(\\d+):([^:}]*):").matcher(users);
                while (m.find()) {
                    int id = Integer.parseInt(m.group(1));
                    String name = m.group(2).trim();
                    if (id == 0) continue;
                    String ln = name.toLowerCase(Locale.ROOT);
                    if (id == 999 || ln.contains("xspace") || name.contains("双开")) {
                        foundId = id; foundName = name; break;
                    }
                }
                xspaceUserId = foundId;
                xspaceName = foundName;
                if (allSpaceUser != 0 && allSpaceUser != foundId) allSpaceUser = 0;
                String cmd = "echo __INST__; pm list packages --user 0; echo __DIS__; pm list packages -d --user 0; echo __EX__; pm list packages -u --user 0";
                if (foundId > 0) {
                    cmd += "; echo __XINST__; pm list packages --user " + foundId
                         + "; echo __XDIS__; pm list packages -d --user " + foundId
                         + "; echo __XEX__; pm list packages -u --user " + foundId;
                }
                String out = runSu(cmd, 30);
                int section = 0;
                for (String line : out.split("\n")) {
                    line = line.trim();
                    if (line.equals("__INST__")) { section = 1; ok = true; continue; }
                    if (line.equals("__DIS__")) { section = 2; continue; }
                    if (line.equals("__EX__")) { section = 3; continue; }
                    if (line.equals("__XINST__")) { section = 4; continue; }
                    if (line.equals("__XDIS__")) { section = 5; continue; }
                    if (line.equals("__XEX__")) { section = 6; continue; }
                    if (line.startsWith("package:")) {
                        String p = line.substring(8).trim();
                        if (section == 1) inst.add(p);
                        else if (section == 2) dis.add(p);
                        else if (section == 3) ex.add(p);
                        else if (section == 4) xInst.add(p);
                        else if (section == 5) xDis.add(p);
                        else if (section == 6) xEx.add(p);
                    }
                }
                ex.addAll(inst);
                xEx.addAll(xInst);
            }
            if (!ok) {
                PackageManager pm = getPackageManager();
                for (ApplicationInfo ai : pm.getInstalledApplications(PackageManager.MATCH_UNINSTALLED_PACKAGES)) {
                    ex.add(ai.packageName);
                    if ((ai.flags & ApplicationInfo.FLAG_INSTALLED) != 0) inst.add(ai.packageName);
                    if (!ai.enabled) dis.add(ai.packageName);
                }
            }
            synchronized (installedPkgs) {
                installedPkgs.clear(); installedPkgs.addAll(inst);
                disabledPkgs.clear(); disabledPkgs.addAll(dis);
                existsPkgs.clear(); existsPkgs.addAll(ex);
                xInstalledPkgs.clear(); xInstalledPkgs.addAll(xInst);
                xDisabledPkgs.clear(); xDisabledPkgs.addAll(xDis);
                xExistsPkgs.clear(); xExistsPkgs.addAll(xEx);
            }
            statesLoaded = true;
            ui.post(() -> styleSpaceBtns());
            if (done != null) ui.post(done);
        }).start();
    }

    private void rebuildAllList() {
        if (allList == null) return;
        String q = searchBox == null ? "" : searchBox.getText().toString().trim().toLowerCase(Locale.ROOT);
        int user = allSpaceUser;
        // 数据源：主空间=全部应用；双开空间=该用户下存在的包（名称/类型借主空间信息）
        List<AppInfo> source = new ArrayList<>();
        if (user == 0) {
            source.addAll(allApps);
        } else {
            Map<String, AppInfo> byPkg = new HashMap<>();
            for (AppInfo a : allApps) byPkg.put(a.pkg, a);
            List<String> pkgs = new ArrayList<>(xExistsPkgs);
            Collections.sort(pkgs);
            for (String pkg : pkgs) {
                AppInfo a = byPkg.get(pkg);
                if (a == null) { a = new AppInfo(); a.pkg = pkg; a.name = pkg; a.system = false; }
                source.add(a);
            }
            Collections.sort(source, (x, y) -> {
                if (x.system != y.system) return x.system ? -1 : 1;
                return x.name.compareToIgnoreCase(y.name);
            });
        }
        matchedApps.clear();
        for (AppInfo a : source) {
            if (filterMode == 1 && !a.system) continue;
            if (filterMode == 2 && a.system) continue;
            if (filterMode == 3 && !favs.containsKey(a.pkg)) continue;
            if (filterMode == 4 && statesLoaded && instSet(user).contains(a.pkg) && !disSet(user).contains(a.pkg)) continue;
            if (!q.isEmpty() && !a.name.toLowerCase(Locale.ROOT).contains(q)
                    && !a.pkg.toLowerCase(Locale.ROOT).contains(q)) continue;
            matchedApps.add(a);
        }
        allList.removeAllViews();
        shownCount = 0;
        renderMoreApps();
        updateAllCount(source.size());
    }
    private void updateAllCount(int sourceTotal) {
        if (allCount == null) return;
        String space = allSpaceUser == 0 ? "主空间" : "双开空间(user " + allSpaceUser + ")";
        allCount.setText(space + "共 " + sourceTotal + " 个应用 · 匹配 " + matchedApps.size()
                + " 个 · 已显示 " + shownCount + " 个"
                + (shownCount < matchedApps.size() ? "（继续下滑加载全部）" : ""));
    }
    /** 分批渲染：全部匹配项都能显示，滚动到底自动续载，不设总数上限 */
    private void renderMoreApps() {
        if (allList == null || shownCount >= matchedApps.size()) return;
        int user = allSpaceUser;
        int end = Math.min(matchedApps.size(), shownCount + LIST_CHUNK);
        // 去掉上一批的「加载更多」按钮
        if (allList.getChildCount() > 0) {
            View last = allList.getChildAt(allList.getChildCount() - 1);
            if ("loadmore".equals(last.getTag())) allList.removeView(last);
        }
        for (int i = shownCount; i < end; i++) {
            final AppInfo a = matchedApps.get(i);
            LinearLayout c = card();
            ((LinearLayout.LayoutParams) c.getLayoutParams()).topMargin = dp(12);
            LinearLayout h = new LinearLayout(this);
            h.setOrientation(LinearLayout.HORIZONTAL); h.setGravity(Gravity.CENTER_VERTICAL);
            h.addView(iconView(a.pkg));
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            boolean risky = RISK.containsKey(a.pkg);
            texts.addView(tv(a.name + (risky ? "  ⚠ 高风险" : ""), 16, risky ? C_RED : C_TEXT, true));
            texts.addView(tv(a.pkg, 12, C_META, false));
            TextView st = tv((a.system ? "系统应用" : "用户应用") + " · " + statusText(a.pkg, user),
                    12, statusColor(a.pkg, user), false);
            st.setPadding(0, dp(2), 0, 0);
            texts.addView(st);
            h.addView(texts);
            c.addView(h);
            // 单行操作：直接卸载/恢复/冻结（当前空间）+ 收藏开关，不必先收藏
            LinearLayout actions = singleActionRow(a.name, a.pkg, user, false);
            boolean inFav = favs.containsKey(a.pkg);
            Button favBtn = actionPill(inFav ? "已收藏" : "＋收藏", inFav ? C_META : C_BLUE);
            favBtn.setOnClickListener(v -> {
                if (favs.containsKey(a.pkg)) {
                    favs.remove(a.pkg); checkedPkgs.remove(a.pkg); toast("已移出收藏: " + a.name);
                } else {
                    favs.put(a.pkg, makeFav(a.name, a.pkg)); toast("已加入收藏: " + a.name);
                }
                saveFavs(); rebuildFavList(); rebuildAllList();
            });
            ((LinearLayout) actions.getChildAt(0)).addView(favBtn);
            c.addView(actions);
            allList.addView(c);
        }
        shownCount = end;
        if (shownCount < matchedApps.size()) {
            Button more = bigBtn("加载更多（还剩 " + (matchedApps.size() - shownCount) + " 个）", C_CARD, C_BLUE);
            more.setTag("loadmore");
            ((LinearLayout.LayoutParams) more.getLayoutParams()).topMargin = dp(12);
            more.setOnClickListener(v -> renderMoreApps());
            allList.addView(more);
        }
        // 计数里的 sourceTotal 用匹配前总数近似刷新已显示数
        String cur = allCount.getText().toString();
        int idx = cur.indexOf("已显示");
        if (idx >= 0) {
            allCount.setText(cur.substring(0, idx) + "已显示 " + shownCount + " 个"
                    + (shownCount < matchedApps.size() ? "（继续下滑加载全部）" : ""));
        }
    }

    // ---------- 开机自动精简（KernelSU 模块） ----------
    private static final String BOOT_MODULE_DIR = "/data/adb/modules/hyperos-debloater-boot";
    private void buildBootCard() {
        LinearLayout c = card();
        ((LinearLayout.LayoutParams) c.getLayoutParams()).topMargin = dp(16);
        c.addView(tv("开机自动精简", 16, C_TEXT, true));
        TextView d = tv("双开空间（XSpace）会把系统包同步装回来（如 Analytics 每次重启复活）。开启后生成 KernelSU 模块，开机自动对收藏清单执行：主空间卸载 + 双开空间冻结，重启回来也会被再次处理。收藏清单改动后点「更新模块」同步。", 12, C_SUB, false);
        d.setPadding(0, dp(4), 0, dp(8));
        c.addView(d);
        bootStatus = tv("模块状态检测中…", 14, C_SUB, false);
        c.addView(bootStatus);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(10), 0, 0);
        Button on = halfBtn("开启 / 更新模块", C_BLUE, Color.WHITE);
        on.setOnClickListener(v -> confirmBootModule(true));
        row.addView(on);
        Button off = halfBtn("关闭并卸载模块", C_BG, C_RED);
        off.setOnClickListener(v -> confirmBootModule(false));
        row.addView(off);
        c.addView(row);
        pageFav.addView(c);
    }
    private void checkBootModule() {
        if (bootStatus == null) return;
        if (rootState != 1) { ui.post(() -> bootStatus.setText("模块状态：需 root 检测")); return; }
        new Thread(() -> {
            String out = runSu("test -f " + BOOT_MODULE_DIR + "/service.sh && echo INSTALLED || echo NONE; "
                    + "grep -q 'com.miui.dmregservice' " + BOOT_MODULE_DIR + "/service.sh 2>/dev/null && echo DMREG_OK; "
                    + "grep -q 'com.mobiletools.systemhelper' " + BOOT_MODULE_DIR + "/service.sh 2>/dev/null && echo TEL_OK", 15);
            boolean installed = out.contains("INSTALLED");
            boolean outdated = installed && !(out.contains("DMREG_OK") && out.contains("TEL_OK"));
            ui.post(() -> bootStatus.setText(!installed
                    ? "模块状态：未安装"
                    : outdated
                        ? "模块状态：已安装，但清单是旧版（缺遥测组件/RegService包名已修正），点「开启 / 更新模块」同步"
                        : "模块状态：已安装（下次开机自动执行，含遥测组件5个）"));
        }).start();
    }
    private String bootServiceScript() {
        StringBuilder sb = new StringBuilder();
        sb.append("#!/system/bin/sh\n");
        sb.append("# 澎湃4 精简工具：开机自动精简（收藏清单快照，改清单后请在应用里更新模块）\n");
        sb.append("until [ \"$(getprop sys.boot_completed)\" = \"1\" ]; do sleep 2; done\n");
        sb.append("sleep 15\n");
        sb.append("XUSER=$(pm list users | grep -oE 'UserInfo\\{999:' | grep -oE '[0-9]+' | head -1)\n");
        sb.append("if [ -z \"$XUSER\" ]; then XUSER=$(pm list users | grep -iE 'xspace|双开' | grep -oE 'UserInfo\\{[0-9]+' | grep -oE '[0-9]+' | head -1); fi\n");
        LinkedHashMap<String, Boolean> pkgs = new LinkedHashMap<>();
        for (Fav f : favs.values()) if (validPkg(f.pkg)) pkgs.put(OLD_DMREG.equals(f.pkg) ? NEW_DMREG : f.pkg, true);
        for (String[][] group : TELEMETRY)
            for (int i = 1; i < group.length; i++) pkgs.put(group[i][1], true); // 遥测5个同步包含
        for (String pkg : pkgs.keySet()) {
            sb.append("pm uninstall --user 0 '").append(pkg).append("' >/dev/null 2>&1\n");
            sb.append("if [ -n \"$XUSER\" ]; then pm disable-user --user $XUSER '").append(pkg).append("' >/dev/null 2>&1; fi\n");
        }
        return sb.toString();
    }
    private void confirmBootModule(boolean enable) {
        if (rootState != 1) { toast(rootState == 0 ? "root 检测中，稍等" : "无 root，先在 KernelSU 授权"); return; }
        if (enable) {
            new AlertDialog.Builder(this).setTitle("开启开机自动精简")
                    .setMessage("将生成 KernelSU 模块到 " + BOOT_MODULE_DIR + "（module.prop + service.sh），下次开机起自动执行：\n\n· 主空间：卸载收藏清单全部 " + favs.size() + " 个（含遥测组件5个）\n· 双开空间：冻结同名包（卸载会被同步装回来，冻结更稳）\n\n收藏清单以后改动，需回来点「更新模块」。关闭时可一键卸载模块。确认？")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("确认开启", (d, w) -> installBootModule())
                    .show();
        } else {
            new AlertDialog.Builder(this).setTitle("关闭开机自动精简")
                    .setMessage("删除 KernelSU 模块 " + BOOT_MODULE_DIR + "，下次开机不再自动精简。已卸载/冻结的应用不会自动恢复。确认？")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("确认关闭", (d, w) -> new Thread(() -> {
                        String out = runSu("rm -rf " + BOOT_MODULE_DIR + " && echo REMOVED", 20);
                        log("开机自动精简模块卸载: " + out);
                        addHistory("关闭开机自动精简", "KernelSU模块", BOOT_MODULE_DIR, out.contains("REMOVED"), out);
                        ui.post(() -> toast(out.contains("REMOVED") ? "模块已卸载" : "卸载失败，看日志"));
                        checkBootModule();
                    }).start())
                    .show();
        }
    }
    private void installBootModule() {
        new Thread(() -> {
            try {
                String prop = "id=hyperos-debloater-boot\nname=澎湃4开机自动精简\nversion=v1.4\nversionCode=2\nauthor=Boss\ndescription=开机自动卸载主空间收藏清单并冻结双开空间同名包\n";
                String propB64 = android.util.Base64.encodeToString(prop.getBytes("UTF-8"), android.util.Base64.NO_WRAP);
                String scriptB64 = android.util.Base64.encodeToString(bootServiceScript().getBytes("UTF-8"), android.util.Base64.NO_WRAP);
                String cmd = "mkdir -p " + BOOT_MODULE_DIR
                        + " && echo " + propB64 + " | base64 -d > " + BOOT_MODULE_DIR + "/module.prop"
                        + " && echo " + scriptB64 + " | base64 -d > " + BOOT_MODULE_DIR + "/service.sh"
                        + " && chmod 755 " + BOOT_MODULE_DIR + "/service.sh"
                        + " && rm -f " + BOOT_MODULE_DIR + "/disable " + BOOT_MODULE_DIR + "/remove"
                        + " && echo INSTALLED";
                String out = runSu(cmd, 30);
                boolean ok = out.contains("INSTALLED");
                log("开机自动精简模块" + (ok ? "已安装/更新" : "安装失败") + ": " + out);
                addHistory("开启开机自动精简", "KernelSU模块", BOOT_MODULE_DIR, ok, out);
                ui.post(() -> toast(ok ? "模块已安装，下次开机自动执行" : "安装失败，看日志"));
            } catch (Exception e) {
                log("安装开机模块出错: " + e.getMessage());
            }
            checkBootModule();
        }).start();
    }

    private void showIoDialog() {
        String[] opts = {"导出：复制 JSON 到剪贴板", "导出：保存为文件", "导入：粘贴 JSON / 包名列表", "导入：从文件选择", "恢复预置22个（合并）"};
        new AlertDialog.Builder(this).setTitle("收藏清单导入 / 导出")
                .setItems(opts, (d, w) -> {
                    if (w == 0) {
                        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(ClipData.newPlainText("favs", exportJson()));
                        toast("已复制 " + favs.size() + " 条收藏 JSON");
                    } else if (w == 1) {
                        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                        i.setType("application/json");
                        i.putExtra(Intent.EXTRA_TITLE, "hyperos-debloater-favs.json");
                        try { startActivityForResult(i, REQ_EXPORT); }
                        catch (Exception e) { toast("打不开文件选择器: " + e.getMessage()); }
                    } else if (w == 2) {
                        EditText et = new EditText(this);
                        et.setHint("粘贴 JSON 数组，或每行一个包名");
                        et.setMinLines(5);
                        new AlertDialog.Builder(this).setTitle("导入收藏（合并，不删现有）")
                                .setView(et)
                                .setNegativeButton("取消", null)
                                .setPositiveButton("导入", (dd, ww) -> {
                                    int[] r = importJson(et.getText().toString());
                                    toast(r[0] >= 0 ? "导入完成，新增 " + r[0] + " 条，跳过 " + r[1] + " 条" : "导入失败，看日志");
                                }).show();
                    } else if (w == 3) {
                        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        i.setType("*/*");
                        try { startActivityForResult(i, REQ_IMPORT); }
                        catch (Exception e) { toast("打不开文件选择器: " + e.getMessage()); }
                    } else {
                        int added = 0;
                        for (String[] p : PRESET) if (!favs.containsKey(p[1])) { favs.put(p[1], makeFav(p[0], p[1])); added++; }
                        saveFavs(); rebuildFavList(); rebuildAllList();
                        toast("已合并预置清单，新增 " + added + " 条");
                    }
                }).show();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        new Thread(() -> { // 文件读写放后台，不卡 UI
            if (req == REQ_EXPORT) {
                try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                    os.write(exportJson().getBytes("UTF-8"));
                    ui.post(() -> toast("已导出 " + favs.size() + " 条"));
                } catch (Exception e) { log("导出文件失败: " + e.getMessage()); }
            } else if (req == REQ_IMPORT) {
                try (InputStream is = getContentResolver().openInputStream(uri);
                     BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"))) {
                    StringBuilder sb = new StringBuilder(); String line;
                    while ((line = br.readLine()) != null) sb.append(line).append("\n");
                    ui.post(() -> {
                        int[] r = importJson(sb.toString());
                        toast(r[0] >= 0 ? "导入完成，新增 " + r[0] + " 条，跳过 " + r[1] + " 条" : "导入失败，看日志");
                    });
                } catch (Exception e) { log("导入文件失败: " + e.getMessage()); }
            }
        }).start();
    }

    // ---------- helpers ----------
    private TextView tv(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD); return t;
    }
    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(radiusDp));
        return g;
    }
    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(rounded(C_CARD, 14)); c.setPadding(dp(16), dp(16), dp(16), dp(16));
        c.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return c;
    }
    private Button bigBtn(String s, int bg, int fg) {
        Button b = new Button(this); b.setText(s); b.setTextSize(16); b.setTextColor(fg);
        b.setBackground(rounded(bg, 12));
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        return b;
    }
    private Button halfBtn(String s, int bg, int fg) {
        Button b = new Button(this); b.setText(s); b.setTextSize(15); b.setTextColor(fg);
        b.setBackground(rounded(bg, 12));
        b.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1);
        lp.setMargins(dp(2), 0, dp(2), 0);
        b.setLayoutParams(lp);
        return b;
    }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
    private void log(String s) {
        ui.post(() -> {
            if (logView == null) { pendingLogs.add(s); return; }
            String cur = logView.getText().toString();
            if (cur.equals("（暂无）")) cur = "";
            String next = cur + "[" + now() + "] " + s + "\n";
            // 日志封顶，避免 TextView 无限膨胀卡顿
            String[] lines = next.split("\n", -1);
            if (lines.length > 220) {
                StringBuilder sb = new StringBuilder("…（更早日志已截断）\n");
                for (int i = lines.length - 200; i < lines.length; i++) sb.append(lines[i]).append("\n");
                next = sb.toString();
            }
            logView.setText(next);
        });
    }

    // ---------- root ----------
    private void requestRoot() {
        rootState = 0;
        ui.post(() -> { rootStatus.setText("正在请求 root…"); rootStatus.setTextColor(C_TEXT); });
        new Thread(() -> {
            String out = runSu("id", 60); // KernelSU 弹窗可能要等用户点，给足60秒
            boolean ok = out.contains("uid=0");
            rootState = ok ? 1 : 2;
            ui.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (ok) { rootStatus.setText("✓ root 已授权"); rootStatus.setTextColor(C_GREEN); }
                else {
                    rootStatus.setText("✗ 无 root 权限，无法卸载/恢复");
                    rootStatus.setTextColor(C_RED);
                    new AlertDialog.Builder(this).setTitle("需要 root")
                            .setMessage("没有拿到 root 权限。\n\nKernelSU：打开 KernelSU 管理器 → 超级用户 → 给「澎湃4 精简工具」授予 root，然后点「重新检测」。\n\n刚才 su 返回：\n" + (out.isEmpty() ? "(无输出)" : out))
                            .setPositiveButton("知道了", null).show();
                }
            });
            refreshStatesAsync(() -> { rebuildFavList(); rebuildAllList(); });
            checkBootModule();
        }).start();
    }

    /** 单条 su 命令：合并 stderr 防管道死锁，带超时强杀 */
    private String runSu(String cmd, int timeoutSec) {
        Process p = null;
        StringBuilder sb = new StringBuilder();
        try {
            p = new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start();
            final Process proc = p;
            Thread reader = new Thread(() -> {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream()))) {
                    String line;
                    while ((line = br.readLine()) != null) synchronized (sb) { sb.append(line).append("\n"); }
                } catch (Exception ignored) {}
            });
            reader.setDaemon(true);
            reader.start();
            if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                synchronized (sb) { sb.append("\n[超时 ").append(timeoutSec).append(" 秒，已强杀]"); }
            }
            reader.join(2000);
        } catch (Exception e) {
            synchronized (sb) { sb.append("ERR: ").append(e.getMessage()); }
        } finally { if (p != null) p.destroy(); }
        synchronized (sb) { return sb.toString().trim(); }
    }

    private boolean applicable(Job j, Op op) {
        if (!statesLoaded) return true; // 状态未知时不拦，命令失败会如实报
        switch (op) {
            case UNINSTALL: return instSet(j.user).contains(j.fav.pkg);
            case RESTORE: return exSet(j.user).contains(j.fav.pkg) && !instSet(j.user).contains(j.fav.pkg);
            case DISABLE: return instSet(j.user).contains(j.fav.pkg) && !disSet(j.user).contains(j.fav.pkg);
            case ENABLE: return disSet(j.user).contains(j.fav.pkg);
        }
        return true;
    }
    private String cmdFor(Job j, Op op) {
        switch (op) {
            case UNINSTALL: return "pm uninstall --user " + j.user + " '" + j.fav.pkg + "'";
            case RESTORE: return "pm install-existing --user " + j.user + " '" + j.fav.pkg + "'";
            case DISABLE: return "pm disable-user --user " + j.user + " '" + j.fav.pkg + "'";
            case ENABLE: return "pm enable --user " + j.user + " '" + j.fav.pkg + "'";
        }
        return "true";
    }
    private boolean successOf(Op op, String out, int code) {
        String o = out.toLowerCase(Locale.ROOT);
        switch (op) {
            case UNINSTALL: return o.contains("success");
            case RESTORE: return o.contains("installed for user");
            case DISABLE: return o.contains("new state: disabled");
            case ENABLE: return o.contains("new state: enabled");
        }
        return code == 0;
    }

    private void confirmJobs(List<Job> sel, Op op, String title, boolean askXspace) {
        if (sel.isEmpty()) { toast("未选择任何软件"); return; }
        if (rootState == 0) { toast("root 检测中，稍等再试"); return; }
        if (rootState != 1) {
            new AlertDialog.Builder(this).setTitle("无 root")
                    .setMessage("先在 KernelSU 管理器里给本应用授权 root，再点「重新检测」。")
                    .setPositiveButton("知道了", null).show();
            return;
        }
        List<Job> todo = new ArrayList<>();
        int skipped = 0;
        for (Job j : sel) {
            if (!validPkg(j.fav.pkg)) { skipped++; continue; }
            if (applicable(j, op)) todo.add(j); else skipped++;
        }
        // 收藏批量时：双开空间同名包可一并处理（勾选才加）
        List<Job> xTodo = new ArrayList<>();
        if (askXspace && xspaceUserId > 0) {
            for (Job j : sel) {
                if (j.user != 0 || !validPkg(j.fav.pkg)) continue;
                Job xj = new Job(j.fav, xspaceUserId);
                if (applicable(xj, op)) xTodo.add(xj);
            }
        }
        if (todo.isEmpty() && xTodo.isEmpty()) {
            toast("没有可" + op.label + "的（" + skipped + " 个状态不符，已跳过）");
            return;
        }
        StringBuilder msg = new StringBuilder();
        msg.append("将").append(op.label).append("以下 ").append(todo.size()).append(" 个软件");
        if (skipped > 0) msg.append("（另有 ").append(skipped).append(" 个状态不符自动跳过）");
        msg.append("：\n\n");
        boolean hasRisk = false, hasX = false;
        for (Job j : todo) {
            Fav f = j.fav;
            if (j.user != 0) hasX = true;
            msg.append(f.risky ? "⚠ " : "· ").append(f.name)
               .append(j.user != 0 ? "（双开空间 user " + j.user + "）" : "").append("\n    ").append(f.pkg).append("\n");
            if (f.risky) { hasRisk = true; msg.append("    ").append(f.riskNote).append("\n"); }
        }
        if (op == Op.UNINSTALL) msg.append("\n方式：pm uninstall --user <空间>（只对该空间卸载，系统分区文件还在，可在本应用恢复）。");
        if (op == Op.DISABLE) msg.append("\n方式：pm disable-user（冻结，不卸载，随时解冻）。");
        if (hasX && op == Op.UNINSTALL) msg.append("\n⚠ 双开空间卸载重启后会被系统同步机制自动装回来，长期有效请改用「冻结」。");
        if (hasX) msg.append("\n双开空间说明：只影响双开里的这个应用（图标/数据在双开侧不可用），主空间同名应用不受影响；恢复用 install-existing --user " + xspaceUserId + "，若双开数据已被系统清理，恢复后可能需重新登录。");
        if (hasRisk && (op == Op.UNINSTALL || op == Op.DISABLE))
            msg.append("\n\n⚠ 含高风险项，处理错可能影响装 APK / 支付 / 通话等功能，确认继续？");

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        TextView msgTv = tv(msg.toString(), 14, C_TEXT, false);
        ScrollView msv = new ScrollView(this);
        msv.addView(msgTv);
        box.addView(msv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.min(dp(420), dp(120) + todo.size() * dp(44))));
        CheckBox xCheck = null;
        if (!xTodo.isEmpty()) {
            xCheck = new CheckBox(this);
            xCheck.setText("同时" + op.label + "双开空间同名包（" + xTodo.size() + " 个，user " + xspaceUserId + "）");
            xCheck.setTextSize(14); xCheck.setTextColor(C_TEXT);
            xCheck.setPadding(0, dp(8), 0, dp(8));
            box.addView(xCheck);
        }
        final CheckBox xc = xCheck;
        new AlertDialog.Builder(this).setTitle(title).setView(box)
                .setNegativeButton("取消", null)
                .setPositiveButton("确认" + op.label, (d, w) -> {
                    List<Job> all = new ArrayList<>(todo);
                    if (xc != null && xc.isChecked()) all.addAll(xTodo);
                    if (all.isEmpty()) { toast("没有可" + op.label + "的"); return; }
                    runBatch(all, op);
                })
                .show();
    }

    private void setBusy(boolean busy) {
        ui.post(() -> {
            for (Button b : actionBtns) b.setEnabled(!busy);
            progressRow.setVisibility(busy ? View.VISIBLE : View.GONE);
        });
    }

    /** 批量：单个 su 会话顺序执行，逐条回进度，可取消，整体超时保护 */
    private void runBatch(List<Job> todo, Op op) {
        batchCancelled = false;
        setBusy(true);
        new Thread(() -> {
            if (op == Op.UNINSTALL || op == Op.DISABLE) autoBackupFavs();
            log("—— 开始" + op.label + " " + todo.size() + " 个 ——");
            ui.post(() -> {
                progressBar.setMax(todo.size()); progressBar.setProgress(0);
                progressText.setText(op.label + "中 0/" + todo.size());
            });
            int ok = 0;
            boolean riskyChanged = false;
            Process p = null;
            try {
                p = new ProcessBuilder("su").redirectErrorStream(true).start();
                batchProc = p;
                OutputStreamWriter w = new OutputStreamWriter(p.getOutputStream(), "UTF-8");
                for (int i = 0; i < todo.size(); i++) {
                    w.write("echo __BEGIN__" + i + "\n");
                    w.write(cmdFor(todo.get(i), op) + "\n");
                    w.write("echo __END__" + i + ":$?\n");
                }
                w.write("exit\n");
                w.flush();
                // 看门狗：整体超时强杀，防 su 挂死
                final Process proc = p;
                Thread watchdog = new Thread(() -> {
                    try { Thread.sleep(180_000); } catch (InterruptedException e) { return; }
                    if (proc.isAlive()) { log("批量操作超时（180秒），已强杀"); proc.destroyForcibly(); }
                });
                watchdog.setDaemon(true);
                watchdog.start();

                BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
                int cur = -1;
                StringBuilder curOut = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) {
                    if (line.startsWith("__BEGIN__")) {
                        cur = Integer.parseInt(line.substring(9).trim());
                        curOut.setLength(0);
                    } else if (line.startsWith("__END__") && cur >= 0) {
                        int code = -1;
                        int colon = line.lastIndexOf(':');
                        if (colon > 0) try { code = Integer.parseInt(line.substring(colon + 1).trim()); } catch (Exception ignored) {}
                        Job job = todo.get(cur);
                        Fav f = job.fav;
                        String out = curOut.toString().trim().replace("\n", " ");
                        boolean good = successOf(op, out, code);
                        if (good) { ok++; if (f.risky) riskyChanged = true; }
                        log((good ? "✓ " : "✗ ") + f.name + " (" + f.pkg + ")[" + job.spaceLabel() + "] → " + (out.isEmpty() ? "(无输出)" : out));
                        addHistory(op.label + "(" + job.spaceLabel() + ")", f.name, f.pkg, good, out);
                        final int done = cur + 1;
                        ui.post(() -> {
                            progressBar.setProgress(done);
                            progressText.setText(op.label + "中 " + done + "/" + todo.size() + " · " + f.name);
                        });
                        cur = -1;
                    } else if (cur >= 0) {
                        curOut.append(line).append("\n");
                    }
                }
                p.waitFor(10, TimeUnit.SECONDS);
                watchdog.interrupt();
            } catch (Exception e) {
                log("批量" + op.label + "出错: " + e.getMessage());
            } finally {
                if (p != null) p.destroy();
                batchProc = null;
            }
            log("—— " + op.label + "完成，成功 " + ok + "/" + todo.size()
                    + (batchCancelled ? "（已取消，未执行的未处理）" : "") + " ——");
            final boolean promptReboot = riskyChanged && ok > 0;
            setBusy(false);
            refreshStatesAsync(() -> {
                rebuildFavList(); rebuildAllList();
                if (promptReboot && !isFinishing() && !isDestroyed()) {
                    new AlertDialog.Builder(this).setTitle("建议重启")
                            .setMessage("刚处理了高风险系统组件，重启后状态最干净。要现在重启吗？")
                            .setNegativeButton("稍后自己重启", null)
                            .setPositiveButton("立即重启", (d, w) ->
                                    new Thread(() -> runSu("svc power reboot || reboot", 15)).start())
                            .show();
                }
            });
        }).start();
    }
}
