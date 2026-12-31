package org.linlinjava.litemall.core.monitor;

/** 一条待发布告警候选：规则名、级别、文案、当前值、阈值（since 由 {@link MonitorAlertService} 维护） */
final class AlertCandidate {

    static final String SEVERITY_CRITICAL = "critical";
    static final String SEVERITY_WARNING = "warning";

    final String rule;
    final String severity;
    final String message;
    final Number value;
    final Number threshold;

    AlertCandidate(String rule, String severity, String message, Number value, Number threshold) {
        this.rule = rule;
        this.severity = severity;
        this.message = message;
        this.value = value;
        this.threshold = threshold;
    }
}
