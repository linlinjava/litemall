package org.linlinjava.litemall.core.config;

/**
 * 可接受业务异常：属于正常业务分支（如并发重复回调发现订单已处理），
 * 不需要打印错误日志，由 GlobalExceptionHandler 静默转换为 {errno, errmsg} 响应。
 * <p>
 * 同为 RuntimeException，在 {@code @Transactional} 方法中抛出同样触发回滚。
 */
public class AcceptLitemallException extends RuntimeException {
    private int code = 500;

    public AcceptLitemallException(String message) {
        super(message);
    }

    public AcceptLitemallException(String message, Throwable cause) {
        super(message, cause);
    }

    public AcceptLitemallException(int code, String message) {
        super(message);
        this.code = code;
    }

    public int getCode() {
        return code;
    }
}