package org.linlinjava.litemall.db.domain;

import java.time.LocalDateTime;

/**
 * IP黑名单表 litemall_ip_blacklist
 */
public class LitemallIpBlacklist {
    private Integer id;
    private String ip;
    private String reason;
    /** 类型：0 SQL注入自动封禁，1 手动封禁 */
    private Byte type;
    /** 过期时间，NULL 表示永久 */
    private LocalDateTime expireTime;
    private LocalDateTime addTime;
    private LocalDateTime updateTime;
    private Boolean deleted;
    /** 状态：0 封禁中，1 已解封 */
    private Byte status;
    private String url;
    private String params;

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getIp() {
        return ip;
    }

    public void setIp(String ip) {
        this.ip = ip;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public Byte getType() {
        return type;
    }

    public void setType(Byte type) {
        this.type = type;
    }

    public LocalDateTime getExpireTime() {
        return expireTime;
    }

    public void setExpireTime(LocalDateTime expireTime) {
        this.expireTime = expireTime;
    }

    public LocalDateTime getAddTime() {
        return addTime;
    }

    public void setAddTime(LocalDateTime addTime) {
        this.addTime = addTime;
    }

    public LocalDateTime getUpdateTime() {
        return updateTime;
    }

    public void setUpdateTime(LocalDateTime updateTime) {
        this.updateTime = updateTime;
    }

    public Boolean getDeleted() {
        return deleted;
    }

    public void setDeleted(Boolean deleted) {
        this.deleted = deleted;
    }

    public Byte getStatus() {
        return status;
    }

    public void setStatus(Byte status) {
        this.status = status;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getParams() {
        return params;
    }

    public void setParams(String params) {
        this.params = params;
    }
}