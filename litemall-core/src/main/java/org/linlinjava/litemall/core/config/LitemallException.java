package org.linlinjava.litemall.core.config;

/**
 * 业务异常：表示需要记录错误日志并向前端返回失败的业务错误。
 * <p>
 * 在 {@code @Transactional} 方法中抛出可触发整体回滚（RuntimeException），
 * 由 GlobalExceptionHandler 统一转换为 {errno, errmsg} 响应。
 */
public class LitemallException extends RuntimeException {
    private int code = 500;

    public LitemallException(String message) {
        super(message);
    }

    public LitemallException(String message, Throwable cause) {
        super(message, cause);
    }

    public LitemallException(int code, String message) {
        super(message);
        this.code = code;
    }

    public int getCode() {
        return code;
    }
}