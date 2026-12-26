package org.linlinjava.litemall.admin.web;

import com.google.code.kaptcha.Producer;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apache.shiro.SecurityUtils;
import org.apache.shiro.authc.AuthenticationException;
import org.apache.shiro.authc.UsernamePasswordToken;
import org.apache.shiro.authz.annotation.RequiresAuthentication;
import org.apache.shiro.subject.Subject;
import org.linlinjava.litemall.admin.service.LogHelper;
import org.linlinjava.litemall.admin.util.Permission;
import org.linlinjava.litemall.admin.util.PermissionUtil;
import org.linlinjava.litemall.core.util.IpUtil;
import org.linlinjava.litemall.core.util.JacksonUtil;
import org.linlinjava.litemall.core.util.ResponseUtil;
import org.linlinjava.litemall.db.domain.LitemallAdmin;
import org.linlinjava.litemall.db.service.LitemallAdminService;
import org.linlinjava.litemall.db.service.LitemallPermissionService;
import org.linlinjava.litemall.db.service.LitemallRoleService;
import org.linlinjava.litemall.db.service.LitemallWeakPasswordService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.imageio.ImageIO;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.*;

import static org.linlinjava.litemall.admin.util.AdminResponseCode.*;

@RestController
@RequestMapping("/admin/auth")
@Validated
public class AdminAuthController {
    private final Log logger = LogFactory.getLog(AdminAuthController.class);

    /** 验证码有效期（秒） */
    private static final int KAPTCHA_EXPIRE_SECONDS = 60;
    /** 触发验证码校验的登录失败次数阈值（账号/IP 任一维度达到即要求验证码） */
    private static final int KAPTCHA_FAIL_THRESHOLD = 3;
    /** 同账号连续登录失败锁定阈值（次） */
    private static final int ACCOUNT_FAIL_LOCK_THRESHOLD = 5;
    /** 账号锁定时长（毫秒）：15 分钟 */
    private static final long ACCOUNT_LOCK_MILLIS = 15 * 60 * 1000L;
    /** 同 IP 登录尝试统计窗口（毫秒）：60 秒 */
    private static final long IP_WINDOW_MILLIS = 60 * 1000L;
    /** 窗口内同 IP 最大登录尝试次数 */
    private static final int IP_WINDOW_MAX_ATTEMPTS = 10;
    /** 登录失败基础延迟（毫秒），随失败次数递增 */
    private static final long FAIL_DELAY_BASE_MILLIS = 300L;
    /** 登录失败最大延迟（毫秒） */
    private static final long FAIL_DELAY_MAX_MILLIS = 3000L;

    @Autowired
    private LitemallAdminService adminService;
    @Autowired
    private LitemallRoleService roleService;
    @Autowired
    private LitemallPermissionService permissionService;
    @Autowired
    private LogHelper logHelper;

    @Autowired
    private Producer kaptchaProducer;

    @Autowired
    private LitemallWeakPasswordService weakPasswordService;

    /**
     * 验证码缓存对象（封装验证码文本及其过期时间）
     */
    private static class KaptchaItem {
        String text;
        long expireAt; // 过期时间戳（毫秒）
        boolean used;  // 是否已被消费

        KaptchaItem(String text, long expireAt) {
            this.text = text;
            this.expireAt = expireAt;
            this.used = false;
        }
    }

    /**
     * 失败/尝试计数记录（次数 + 最后更新时间，用于过期清理）
     */
    private static class FailRecord {
        int count;
        long lastAt;

        FailRecord(int count, long lastAt) {
            this.count = count;
            this.lastAt = lastAt;
        }
    }

    /**
     * 账号失败计数（用于账号锁定），key 为用户名。
     * 注：内存态计数适用于单实例部署；多实例部署需替换为 Redis 等共享存储。
     */
    private static final Map<String, FailRecord> accountFailMap = new HashMap<>();

    /**
     * IP 登录尝试计数（用于 IP 限速），key 为客户端 IP
     */
    private static final Map<String, FailRecord> ipAttemptMap = new HashMap<>();

    /**
     * IP 凭据失败计数（用于触发验证码），key 为客户端 IP
     */
    private static final Map<String, FailRecord> ipFailMap = new HashMap<>();

    @GetMapping("/kaptcha")
    public Object kaptcha(HttpServletRequest request) {
        Map<String, Object> result = doKaptcha(request);
        if (result != null) {
            return ResponseUtil.ok(result);
        }
        return ResponseUtil.fail();
    }

    /**
     * 生成图形验证码。
     * 返回 { captchaKey, captchaImg }，前端需在登录时回传 captchaKey。
     */
    private Map<String, Object> doKaptcha(HttpServletRequest request) {
        // 生成验证码文本（转小写便于后续忽略大小写比对）
        String text = kaptchaProducer.createText();
        BufferedImage image = kaptchaProducer.createImage(text);

        // 生成唯一 key，绑定到 session
        String captchaKey = UUID.randomUUID().toString();
        long expireAt = System.currentTimeMillis() + KAPTCHA_EXPIRE_SECONDS * 1000L;
        KaptchaItem item = new KaptchaItem(text, expireAt);

        HttpSession session = request.getSession();
        session.setAttribute("kaptcha_" + captchaKey, item);

        // 也保留一份旧的 key 列表以便清理（可选）
        @SuppressWarnings("unchecked")
        Set<String> keys = (Set<String>) session.getAttribute("kaptcha_keys");
        if (keys == null) {
            keys = new HashSet<>();
            session.setAttribute("kaptcha_keys", keys);
        }
        keys.add(captchaKey);

        try {
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            ImageIO.write(image, "jpeg", outputStream);
            String base64 = Base64.getEncoder().encodeToString(outputStream.toByteArray());
            String captchaImg = "data:image/jpeg;base64," + base64.replaceAll("\r\n", "");

            Map<String, Object> result = new HashMap<>();
            result.put("captchaKey", captchaKey);
            result.put("captchaImg", captchaImg);
            return result;
        } catch (IOException e) {
            logger.error("生成验证码图片失败", e);
            return null;
        }
    }

    /*
     *  { username : value, password : value, code : value, captchaKey : value }
     */
    @PostMapping("/login")
    public Object login(@RequestBody String body, HttpServletRequest request) {
        String username = JacksonUtil.parseString(body, "username");
        String password = JacksonUtil.parseString(body, "password");
        String code = JacksonUtil.parseString(body, "code");
        String captchaKey = JacksonUtil.parseString(body, "captchaKey");

        if (StringUtils.isEmpty(username) || StringUtils.isEmpty(password)) {
            return ResponseUtil.badArgument();
        }

        HttpSession session = request.getSession();
        // 安全计数场景使用可信客户端 IP：仅可信代理（内网/回环直连）设置的
        // X-Forwarded-For 才被采信，防止伪造代理头轮换 IP 绕过 IP 限流
        String clientIp = IpUtil.getTrustedClientIp(request);

        // 1. IP 限速：窗口内尝试次数过多直接拒绝（不论成败），防止高频爆破；
        //    响应伪装为普通登录失败，不暴露限流是否触发
        if (registerIpAttempt(clientIp)) {
            logHelper.logAuthFail("登录", "IP请求过于频繁");
            return ResponseUtil.fail(ADMIN_INVALID_ACCOUNT, "用户帐号或密码不正确");
        }

        // 2. 账号锁定检查：同账号连续登录失败达到阈值后锁定一段时间；
        //    响应同样伪装为普通登录失败，不暴露账号是否处于锁定状态
        if (isAccountLocked(username)) {
            logHelper.logAuthFail("登录", "账号登录失败次数过多被锁定");
            return ResponseUtil.fail(ADMIN_INVALID_ACCOUNT, "用户帐号或密码不正确");
        }

        // 3. 验证码校验：该账号或该 IP 近期凭据失败达到阈值后强制要求（触发前
        //    由账号锁定、IP 限速与失败延迟兜底）；触发后任何校验失败立即终止，
        //    验证码缺失、key 无效、过期、已使用、不匹配均与普通登录失败返回
        //    完全一致的错误码与文案（仅附带新验证码供前端展示输入框），
        //    避免构成可区分服务端状态的响应预言机
        if (needKaptcha(username, clientIp) && !verifyKaptcha(session, captchaKey, code)) {
            return ResponseUtil.fail(ADMIN_INVALID_ACCOUNT, "用户帐号或密码不正确", doKaptcha(request));
        }

        // 4. 凭据校验：所有认证失败（账号不存在/锁定/密码错误）统一返回一致的
        //    错误码与文案，避免账号枚举
        Subject currentUser = SecurityUtils.getSubject();
        try {
            currentUser.login(new UsernamePasswordToken(username, password));
        } catch (AuthenticationException ae) {
            logHelper.logAuthFail("登录", "用户帐号或密码不正确");
            int failCount = recordAccountFail(username);
            recordIpFail(clientIp);
            applyFailDelay(failCount);
            // 下次登录将要求验证码时，随响应下发新验证码，前端据此展示验证码输入框
            if (needKaptcha(username, clientIp)) {
                return ResponseUtil.fail(ADMIN_INVALID_ACCOUNT, "用户帐号或密码不正确", doKaptcha(request));
            }
            return ResponseUtil.fail(ADMIN_INVALID_ACCOUNT, "用户帐号或密码不正确");
        }

        // 登录成功：清空该账号与该 IP 的失败计数
        clearAccountFailCount(username);
        clearIpFailCount(clientIp);
        // 清理 session 中的过期验证码 key
        cleanExpiredKaptchaKeys(session);

        currentUser = SecurityUtils.getSubject();
        LitemallAdmin admin = (LitemallAdmin) currentUser.getPrincipal();
        admin.setLastLoginIp(clientIp);
        admin.setLastLoginTime(LocalDateTime.now());
        adminService.updateById(admin);

        logHelper.logAuthSucceed("登录");

        // 检查密码是否为弱口令
        boolean weakPassword = weakPasswordService.isWeakPassword(password);

        // userInfo
        Map<String, Object> adminInfo = new HashMap<String, Object>();
        adminInfo.put("nickName", admin.getUsername());
        adminInfo.put("avatar", admin.getAvatar());

        Map<Object, Object> result = new HashMap<Object, Object>();
        result.put("token", currentUser.getSession().getId());
        result.put("adminInfo", adminInfo);
        result.put("weakPassword", weakPassword);
        return ResponseUtil.ok(result);
    }

    /**
     * 校验验证码（通过 captchaKey 定位 session 中存储的一次性验证码）。
     * 严格一次性消费：无论校验结果如何，验证码在校验后立即从 session 移除，
     * 校验失败同样作废，防止同一验证码被反复尝试。
     * @return true 表示验证通过
     */
    private boolean verifyKaptcha(HttpSession session, String captchaKey, String code) {
        if (captchaKey == null || captchaKey.isEmpty() || code == null || code.isEmpty()) {
            return false;
        }
        KaptchaItem item = (KaptchaItem) session.getAttribute("kaptcha_" + captchaKey);
        // 校验即消费：立即从 session 中移除
        session.removeAttribute("kaptcha_" + captchaKey);
        if (item == null || item.used) {
            return false;
        }
        if (System.currentTimeMillis() > item.expireAt) {
            return false;
        }
        return code.compareToIgnoreCase(item.text) == 0;
    }

    /**
     * 记录一次 IP 登录尝试，并判断是否超出窗口内尝试上限。
     * @return true 表示已被限流
     */
    private synchronized boolean registerIpAttempt(String ip) {
        long now = System.currentTimeMillis();
        pruneStale(ipAttemptMap, IP_WINDOW_MILLIS, now);
        FailRecord rec = ipAttemptMap.get(ip);
        if (rec == null) {
            ipAttemptMap.put(ip, new FailRecord(1, now));
            return false;
        }
        if (now - rec.lastAt > IP_WINDOW_MILLIS) {
            rec.count = 1;
            rec.lastAt = now;
            return false;
        }
        rec.count++;
        rec.lastAt = now;
        return rec.count > IP_WINDOW_MAX_ATTEMPTS;
    }

    /**
     * 判断账号是否因连续登录失败被锁定（锁定到期自动解锁）。
     */
    private synchronized boolean isAccountLocked(String username) {
        long now = System.currentTimeMillis();
        pruneStale(accountFailMap, ACCOUNT_LOCK_MILLIS, now);
        FailRecord rec = accountFailMap.get(username);
        if (rec == null) {
            return false;
        }
        if (now - rec.lastAt >= ACCOUNT_LOCK_MILLIS) {
            accountFailMap.remove(username);
            return false;
        }
        return rec.count >= ACCOUNT_FAIL_LOCK_THRESHOLD;
    }

    /**
     * 记录一次账号登录失败，返回连续失败次数。
     */
    private synchronized int recordAccountFail(String username) {
        long now = System.currentTimeMillis();
        FailRecord rec = accountFailMap.get(username);
        if (rec == null || now - rec.lastAt >= ACCOUNT_LOCK_MILLIS) {
            rec = new FailRecord(0, now);
            accountFailMap.put(username, rec);
        }
        rec.count++;
        rec.lastAt = now;
        return rec.count;
    }

    private synchronized void clearAccountFailCount(String username) {
        accountFailMap.remove(username);
    }

    /**
     * 判断本次登录是否需要验证码：该账号或该 IP 近期凭据失败次数
     * 达到阈值即要求（成功登录或记录过期后自动解除）。
     */
    private synchronized boolean needKaptcha(String username, String ip) {
        long now = System.currentTimeMillis();
        FailRecord acc = accountFailMap.get(username);
        if (acc != null && now - acc.lastAt < ACCOUNT_LOCK_MILLIS
                && acc.count >= KAPTCHA_FAIL_THRESHOLD) {
            return true;
        }
        pruneStale(ipFailMap, ACCOUNT_LOCK_MILLIS, now);
        FailRecord ipFail = ipFailMap.get(ip);
        if (ipFail == null) {
            return false;
        }
        if (now - ipFail.lastAt >= ACCOUNT_LOCK_MILLIS) {
            ipFailMap.remove(ip);
            return false;
        }
        return ipFail.count >= KAPTCHA_FAIL_THRESHOLD;
    }

    /**
     * 记录一次 IP 凭据失败，返回连续失败次数。
     */
    private synchronized int recordIpFail(String ip) {
        long now = System.currentTimeMillis();
        FailRecord rec = ipFailMap.get(ip);
        if (rec == null || now - rec.lastAt >= ACCOUNT_LOCK_MILLIS) {
            rec = new FailRecord(0, now);
            ipFailMap.put(ip, rec);
        }
        rec.count++;
        rec.lastAt = now;
        return rec.count;
    }

    private synchronized void clearIpFailCount(String ip) {
        ipFailMap.remove(ip);
    }

    /**
     * 登录失败延迟：随失败次数递增，增大在线爆破的时间成本（上限保护）。
     */
    private void applyFailDelay(int failCount) {
        long delay = Math.min((long) failCount * FAIL_DELAY_BASE_MILLIS, FAIL_DELAY_MAX_MILLIS);
        if (delay <= 0) {
            return;
        }
        try {
            Thread.sleep(delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 清理长时间无更新的计数记录，防止内存无限增长。
     */
    private static void pruneStale(Map<String, FailRecord> map, long ttlMillis, long now) {
        if (map.size() < 1024) {
            return;
        }
        map.values().removeIf(rec -> now - rec.lastAt >= ttlMillis);
    }

    /**
     * 清除指定 IP 的登录尝试计数（供外部调用，例如重置密码后）。
     */
    public static synchronized void clearLoginFailCount(String ip) {
        if (ip != null && !ip.isEmpty()) {
            ipAttemptMap.remove(ip);
            ipFailMap.remove(ip);
        }
    }

    /**
     * 清除指定账号的登录失败计数并解锁（供外部调用，例如管理员重置密码后）。
     */
    public static synchronized void clearAccountLock(String username) {
        if (username != null && !username.isEmpty()) {
            accountFailMap.remove(username);
        }
    }

    /**
     * 清理 session 中已过期的验证码 key
     */
    @SuppressWarnings("unchecked")
    private void cleanExpiredKaptchaKeys(HttpSession session) {
        Set<String> keys = (Set<String>) session.getAttribute("kaptcha_keys");
        if (keys == null) return;
        long now = System.currentTimeMillis();
        Iterator<String> it = keys.iterator();
        while (it.hasNext()) {
            String key = it.next();
            KaptchaItem item = (KaptchaItem) session.getAttribute("kaptcha_" + key);
            if (item == null || item.used || item.expireAt < now) {
                session.removeAttribute("kaptcha_" + key);
                it.remove();
            }
        }
    }

    /*
     *
     */
    @RequiresAuthentication
    @PostMapping("/logout")
    public Object logout() {
        Subject currentUser = SecurityUtils.getSubject();

        logHelper.logAuthSucceed("退出");
        currentUser.logout();
        return ResponseUtil.ok();
    }


    @RequiresAuthentication
    @GetMapping("/info")
    public Object info() {
        Subject currentUser = SecurityUtils.getSubject();
        LitemallAdmin admin = (LitemallAdmin) currentUser.getPrincipal();

        Map<String, Object> data = new HashMap<>();
        data.put("name", admin.getUsername());
        data.put("avatar", admin.getAvatar());

        Integer[] roleIds = admin.getRoleIds();
        Set<String> roles = roleService.queryByIds(roleIds);
        Set<String> permissions = permissionService.queryByRoleIds(roleIds);
        data.put("roles", roles);
        // NOTE
        // 这里需要转换perms结构，因为对于前端而已API形式的权限更容易理解
        data.put("perms", toApi(permissions));
        return ResponseUtil.ok(data);
    }

    @Autowired
    private ApplicationContext context;
    /**
     * 一个权限码可能对应多个接口（例如 admin:order:read 同时用于订单详情和列表），
     * 必须聚合成列表，否则后注册的接口会把先注册的覆盖掉，导致前端按接口串判断的按钮消失。
     * （回迁自 etm 的聚合修复；基线 Map&lt;String,String&gt; 还会把未匹配权限的 null 塞入结果集）
     */
    private HashMap<String, List<String>> systemPermissionsMap = null;

    private synchronized Collection<String> toApi(Set<String> permissions) {
        if (systemPermissionsMap == null) {
            HashMap<String, List<String>> map = new HashMap<>();
            final String basicPackage = "org.linlinjava.litemall.admin";
            List<Permission> systemPermissions = PermissionUtil.listPermission(context, basicPackage);
            for (Permission permission : systemPermissions) {
                String perm = permission.getRequiresPermissions().value()[0];
                String api = permission.getApi();
                if (api == null || api.isEmpty()) {
                    continue;
                }
                map.computeIfAbsent(perm, k -> new ArrayList<>()).add(api);
            }
            systemPermissionsMap = map;
        }

        Collection<String> apis = new HashSet<>();
        for (String perm : permissions) {
            if (perm.equals("*")) {
                apis.clear();
                apis.add("*");
                return apis;
            }
            List<String> apiList = systemPermissionsMap.get(perm);
            if (apiList != null) {
                apis.addAll(apiList);
            }
        }
        return apis;
    }

    @GetMapping("/401")
    public Object page401() {
        return ResponseUtil.unlogin();
    }

    @GetMapping("/index")
    public Object pageIndex() {
        return ResponseUtil.ok();
    }

    @GetMapping("/403")
    public Object page403() {
        return ResponseUtil.unauthz();
    }
}