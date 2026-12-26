package org.linlinjava.litemall.wx.util;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.Map;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTCreationException;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.interfaces.Claim;
import com.auth0.jwt.interfaces.DecodedJWT;

/**
 * 微信端 JWT 工具。
 * <p>
 * 签名密钥不硬编码：旧密钥 "X-Litemall-Token" 随开源代码公开，
 * 任何人都可伪造任意 userId 的 token 接管用户，故禁止使用。当前机制：
 * <ul>
 *   <li>密钥经 litemall.wx.jwt-secret（或环境变量 LITEMALL_WX_JWT_SECRET）注入，长度至少 32 字符；</li>
 *   <li>配置为公开旧值或长度不足时，启动即失败（fail-fast）；</li>
 *   <li>未配置时启动生成 256 位随机密钥并告警：重启后 token 全部失效，
 *       多实例部署必须配置同一共享密钥。</li>
 * </ul>
 * token 有效期保持 2 小时，不放宽。
 */
public class JwtHelper {
	private static final Log logger = LogFactory.getLog(JwtHelper.class);

	/** 公开已知的旧密钥，禁止使用 */
	static final String LEGACY_PUBLIC_SECRET = "X-Litemall-Token";
	/** 密钥最小长度（字符） */
	private static final int MIN_SECRET_LENGTH = 32;

	/** 签名密钥，由 JwtSecretConfig 在启动时注入 */
	private static volatile String secret;

	// 签名是有谁生成
	static final String ISSUSER = "LITEMALL";
	// 签名的主题
	static final String SUBJECT = "this is litemall token";
	// 签名的观众
	static final String AUDIENCE = "MINIAPP";

	/**
	 * 启动时配置签名密钥（由 JwtSecretConfig 调用）。
	 *
	 * @param configuredSecret 配置注入的密钥；null/空白表示未配置
	 * @throws IllegalStateException 配置为公开旧值或长度不足时抛出，阻断启动
	 */
	public static void configure(String configuredSecret) {
		if (configuredSecret == null || configuredSecret.trim().isEmpty()) {
			byte[] bytes = new byte[32];
			new SecureRandom().nextBytes(bytes);
			secret = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
			logger.warn("未配置 litemall.wx.jwt-secret，已为本次启动生成随机 JWT 密钥。"
					+ "重启后所有 token 将失效；多实例部署必须配置同一共享密钥"
					+ "（litemall.wx.jwt-secret 或环境变量 LITEMALL_WX_JWT_SECRET，长度>=32）。");
			return;
		}
		String trimmed = configuredSecret.trim();
		if (LEGACY_PUBLIC_SECRET.equals(trimmed)) {
			throw new IllegalStateException("litemall.wx.jwt-secret 不能使用公开已知的旧密钥 \""
					+ LEGACY_PUBLIC_SECRET + "\"（任何人都可伪造用户 token），请配置长度>=32 的随机密钥。");
		}
		if (trimmed.length() < MIN_SECRET_LENGTH) {
			throw new IllegalStateException("litemall.wx.jwt-secret 长度必须>=" + MIN_SECRET_LENGTH
					+ " 字符，当前长度 " + trimmed.length() + "。");
		}
		secret = trimmed;
		logger.info("JWT 签名密钥已从配置加载（长度 " + trimmed.length() + "）。");
	}

	private static String secret() {
		String s = secret;
		if (s == null) {
			throw new IllegalStateException("JWT 密钥未初始化：JwtSecretConfig 未执行，请检查组件扫描配置。");
		}
		return s;
	}

	public String createToken(Integer userId){
		try {
		    Algorithm algorithm = Algorithm.HMAC256(secret());
		    Map<String, Object> map = new HashMap<String, Object>();
		    Date nowDate = new Date();
		    // 过期时间：2小时
		    Date expireDate = getAfterDate(nowDate,0,0,0,2,0,0);
	        map.put("alg", "HS256");
	        map.put("typ", "JWT");
		    String token = JWT.create()
		    	// 设置头部信息 Header
		    	.withHeader(map)
		    	// 设置 载荷 Payload
		    	.withClaim("userId", userId)
		        .withIssuer(ISSUSER)
		        .withSubject(SUBJECT)
		        .withAudience(AUDIENCE)
		        // 生成签名的时间
		        .withIssuedAt(nowDate)
		        // 签名过期的时间
		        .withExpiresAt(expireDate)
		        // 签名 Signature
		        .sign(algorithm);
		    return token;
		} catch (JWTCreationException exception){
			logger.error("创建 JWT 失败", exception);
		}
		return null;
	}

	public Integer verifyTokenAndGetUserId(String token) {
		try {
		    Algorithm algorithm = Algorithm.HMAC256(secret());
		    JWTVerifier verifier = JWT.require(algorithm)
		        .withIssuer(ISSUSER)
		        .build();
		    DecodedJWT jwt = verifier.verify(token);
		    Map<String, Claim> claims = jwt.getClaims();
		    Claim claim = claims.get("userId");
		    return claim.asInt();
		} catch (JWTVerificationException exception){
			// 验证失败（篡改/过期/密钥不符）按未登录处理
		}

		return 0;
	}

	public  Date getAfterDate(Date date, int year, int month, int day, int hour, int minute, int second){
		if(date == null){
			date = new Date();
		}

		Calendar cal = new GregorianCalendar();

		cal.setTime(date);
		if(year != 0){
			cal.add(Calendar.YEAR, year);
		}
		if(month != 0){
			cal.add(Calendar.MONTH, month);
		}
		if(day != 0){
			cal.add(Calendar.DATE, day);
		}
		if(hour != 0){
			cal.add(Calendar.HOUR_OF_DAY, hour);
		}
		if(minute != 0){
			cal.add(Calendar.MINUTE, minute);
		}
		if(second != 0){
			cal.add(Calendar.SECOND, second);
		}
		return cal.getTime();

	}

}