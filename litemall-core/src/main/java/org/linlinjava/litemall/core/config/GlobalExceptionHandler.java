package org.linlinjava.litemall.core.config;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.linlinjava.litemall.core.util.IpUtil;
import org.linlinjava.litemall.core.util.ResponseUtil;
import org.springframework.core.annotation.Order;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartException;

import javax.servlet.http.HttpServletRequest;
import javax.validation.ConstraintViolation;
import javax.validation.ConstraintViolationException;
import javax.validation.ValidationException;
import java.util.Set;

/**
 * 全局异常处理（回迁自 etm 并适配 Spring 5.1 / javax）。
 * <p>
 * 分级策略：
 * 1. 客户端参数类错误（类型不匹配、缺参、请求体解析失败、上传超限等）降为 WARN，不打印堆栈；
 * 2. SQL 语法异常记录来源 IP（可信代理识别），对外只返回通用参数错误，不泄露 SQL 细节；
 * 3. LitemallException 业务异常记录 ERROR 并返回业务码；AcceptLitemallException 属正常业务分支，静默返回；
 * 4. 其余未知异常记录 ERROR 堆栈，对外返回通用系统错误，避免堆栈泄露。
 */
@ControllerAdvice
@Order
public class GlobalExceptionHandler {

    private Log logger = LogFactory.getLog(GlobalExceptionHandler.class);

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseBody
    public Object badArgumentHandler(IllegalArgumentException e) {
        logger.error(e.getMessage(), e);
        return ResponseUtil.badArgumentValue();
    }

    @ExceptionHandler(BadSqlGrammarException.class)
    @ResponseBody
    public Object badSqlGrammarHandler(BadSqlGrammarException e, HttpServletRequest request) {
        // 记录来源 IP 便于溯源（可能是注入探测导致的语法错误），对外不暴露 SQL 细节
        String ip = IpUtil.getTrustedClientIp(request);
        logger.error("BadSqlGrammarException from IP: " + ip);
        logger.error(e.getMessage());
        return ResponseUtil.badArgumentValue();
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    @ResponseBody
    public Object badArgumentHandler(MethodArgumentTypeMismatchException e, HttpServletRequest request) {
        // 客户端传参类型错误（如 NaN、undefined、订单号当 id），属正常 400，降为 WARN
        logger.warn("参数转换失败，参数：" + e.getName() + "，信息：" + e.getLocalizedMessage()
                + "，url:" + (request == null ? "" : request.getRequestURL()));
        return ResponseUtil.badArgumentValue();
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    @ResponseBody
    public Object httpRequestMethodNotSupportedHandler(HttpRequestMethodNotSupportedException e, HttpServletRequest request) {
        logger.warn("HttpRequestMethodNotSupportedException " + e.getMessage() + " "
                + (request == null ? "" : request.getRequestURL()));
        return ResponseUtil.badArgumentValue();
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    @ResponseBody
    public Object badArgumentHandler(MissingServletRequestParameterException e) {
        logger.warn(e.getMessage());
        return ResponseUtil.badArgumentValue();
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseBody
    public Object badArgumentHandler(HttpMessageNotReadableException e, HttpServletRequest request) {
        logger.warn("请求体解析失败：" + e.getMessage() + "，url:"
                + (request == null ? "" : request.getMethod() + " " + request.getRequestURL()));
        return ResponseUtil.badArgumentValue();
    }

    @ExceptionHandler(MultipartException.class)
    @ResponseBody
    public Object multipartHandler(MultipartException e) {
        // 上传超限或客户端中断上传，属客户端问题，降为 WARN
        logger.warn("文件上传失败：" + (e.getMessage() == null ? "" : e.getMessage()));
        return ResponseUtil.badArgumentValue();
    }

    @ExceptionHandler(ValidationException.class)
    @ResponseBody
    public Object badArgumentHandler(ValidationException e) {
        logger.error(e.getMessage(), e);
        if (e instanceof ConstraintViolationException) {
            ConstraintViolationException exs = (ConstraintViolationException) e;
            Set<ConstraintViolation<?>> violations = exs.getConstraintViolations();
            for (ConstraintViolation<?> item : violations) {
                // 使用标准 API 获取属性路径，避免依赖 Hibernate Validator 内部类
                String message = item.getPropertyPath().toString() + item.getMessage();
                return ResponseUtil.fail(402, message);
            }
        }
        return ResponseUtil.badArgumentValue();
    }

    @ExceptionHandler(LitemallException.class)
    @ResponseBody
    public Object badArgumentHandler(LitemallException e) {
        logger.error(e.getMessage(), e);
        return ResponseUtil.fail(e.getCode(), e.getMessage());
    }

    @ExceptionHandler(AcceptLitemallException.class)
    @ResponseBody
    public Object badArgumentHandler(AcceptLitemallException e) {
        // 可接受业务报错（如并发重复回调），不需要打印错误日志
        return ResponseUtil.fail(e.getCode(), e.getMessage());
    }

    @ExceptionHandler(Exception.class)
    @ResponseBody
    public Object seriousHandler(Exception e) {
        logger.error(e.getMessage(), e);
        return ResponseUtil.serious();
    }
}