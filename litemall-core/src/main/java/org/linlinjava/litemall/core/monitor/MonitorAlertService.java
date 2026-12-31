package org.linlinjava.litemall.core.monitor;

import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 应用内告警服务：每 60 秒评估一轮规则（规则见 {@link MonitorAlertEvaluator}），
 * 维护「当前生效告警」的去重状态与不可变快照，供 {@code GET /admin/monitor/metrics} 读取。
 *
 * <p>对外语义：
 * <ul>
 * <li>{@link #evaluate()}：同一规则持续满足时只保留一条告警并沿用首次触发时间 {@code since}；
 * 仅在新出现或严重级别变化时按级别打一次日志（critical → error，warning → warn），
 * 恢复时打一次恢复日志并从生效列表移除；</li>
 * <li>{@link #alerts()}：返回不可变快照，按 severity（critical 在前）再按 rule 升序，
 * 字段为 rule / severity / message / value / threshold / since；</li>
 * <li>主动提醒：新出现的告警与恢复各通过 {@link AlertWebhookNotifier} 推送一次，持续存在与
 * 仅级别变化不重复推送（推送器未启用或无 bean 时静默跳过）；</li>
 * <li>MeterRegistry 缺失（如 core 模块轻量单测）时 evaluate 安全 no-op，alerts 返回空列表。</li>
 * </ul>
 */
@Component
public class MonitorAlertService {

    private static final Logger log = LoggerFactory.getLogger(MonitorAlertService.class);

    /** 评估器；registry 缺失时为 null（全部方法降级为 no-op） */
    private final MonitorAlertEvaluator evaluator;
    /** 告警推送器；未配置或旧构造装配时为 null（不推送） */
    private final AlertWebhookNotifier notifier;
    /** 当前生效告警，key = rule */
    private final Map<String, ActiveAlert> active = new LinkedHashMap<String, ActiveAlert>();
    /** 对外不可变快照（按 severity、rule 排序） */
    private volatile List<Map<String, Object>> snapshot = Collections.emptyList();

    /** Spring 构造：MeterRegistry 缺失时降级为 no-op；推送器由容器提供，缺失则不推送 */
    @Autowired
    public MonitorAlertService(ObjectProvider<MeterRegistry> registryProvider,
                               ObjectProvider<AlertWebhookNotifier> notifierProvider) {
        this(registryProvider == null ? null : registryProvider.getIfAvailable(),
                notifierProvider == null ? null : notifierProvider.getIfAvailable());
    }

    /** 兼容旧装配：只有注册表，不推送 */
    public MonitorAlertService(ObjectProvider<MeterRegistry> registryProvider) {
        this(registryProvider, (ObjectProvider<AlertWebhookNotifier>) null);
    }

    /** 供单测直接注入注册表（不推送） */
    public MonitorAlertService(MeterRegistry registry) {
        this(registry, (AlertWebhookNotifier) null);
    }

    /** 供单测直接注入注册表与推送器 */
    public MonitorAlertService(MeterRegistry registry, AlertWebhookNotifier notifier) {
        this.evaluator = registry == null ? null : new MonitorAlertEvaluator(registry);
        this.notifier = notifier;
    }

    /** 定时评估（每 60 秒；首次延迟 60 秒，避开启动抖动）；public 供单测直接调用 */
    @Scheduled(initialDelay = 60000, fixedDelay = 60000)
    public synchronized void evaluate() {
        if (evaluator == null) {
            return;
        }
        publish(evaluator.evaluate());
    }

    /** 当前生效告警的不可变快照：critical 在前，再按 rule 升序 */
    public List<Map<String, Object>> alerts() {
        return snapshot;
    }

    private void publish(Map<String, AlertCandidate> candidates) {
        Map<String, ActiveAlert> merged = new LinkedHashMap<String, ActiveAlert>();
        List<ActiveAlert> appearedAlerts = new ArrayList<ActiveAlert>();
        for (Map.Entry<String, AlertCandidate> entry : candidates.entrySet()) {
            AlertCandidate candidate = entry.getValue();
            ActiveAlert previous = active.get(entry.getKey());
            if (previous == null) {
                ActiveAlert appeared = new ActiveAlert(candidate, System.currentTimeMillis());
                merged.put(entry.getKey(), appeared);
                logAppear(appeared);
                appearedAlerts.add(appeared);
                continue;
            }
            // 持续满足：沿用首次触发时间 since，不重复打日志
            ActiveAlert carried = new ActiveAlert(candidate, previous.since);
            merged.put(entry.getKey(), carried);
            if (!previous.severity().equals(candidate.severity)) {
                // 严重级别变化（如 warning→critical）视为一次新的告警状态，按新级别打一次日志
                logAppear(carried);
            }
        }
        List<ActiveAlert> recoveredAlerts = new ArrayList<ActiveAlert>();
        for (ActiveAlert previous : active.values()) {
            if (!candidates.containsKey(previous.rule())) {
                log.info("告警恢复：rule={} severity={} 持续 {} 毫秒",
                        previous.rule(), previous.severity(), System.currentTimeMillis() - previous.since);
                recoveredAlerts.add(previous);
            }
        }
        active.clear();
        active.putAll(merged);
        snapshot = snapshotOf(merged.values());
        // 状态与快照更新完成后再统一推送，避免发送耗时影响快照更新时机
        notifyChanged(appearedAlerts, recoveredAlerts);
    }

    /** 新出现与恢复各推送一次；持续存在与仅级别变化不推送 */
    private void notifyChanged(List<ActiveAlert> appeared, List<ActiveAlert> recovered) {
        if (notifier == null) {
            return;
        }
        for (ActiveAlert alert : appeared) {
            notifier.sendAppeared(alert.rule(), alert.severity(), alert.message());
        }
        for (ActiveAlert alert : recovered) {
            notifier.sendRecovered(alert.rule(), alert.severity(), alert.message());
        }
    }

    private static void logAppear(ActiveAlert alert) {
        if (AlertCandidate.SEVERITY_CRITICAL.equals(alert.severity())) {
            log.error("告警触发：rule={} severity={} value={} threshold={} message={}",
                    alert.rule(), alert.severity(), alert.value(), alert.threshold(), alert.message());
        } else {
            log.warn("告警触发：rule={} severity={} value={} threshold={} message={}",
                    alert.rule(), alert.severity(), alert.value(), alert.threshold(), alert.message());
        }
    }

    private static List<Map<String, Object>> snapshotOf(Collection<ActiveAlert> alerts) {
        List<ActiveAlert> sorted = new ArrayList<ActiveAlert>(alerts);
        sorted.sort(new Comparator<ActiveAlert>() {
            @Override
            public int compare(ActiveAlert left, ActiveAlert right) {
                int bySeverity = Integer.compare(severityRank(left.severity()),
                        severityRank(right.severity()));
                return bySeverity != 0 ? bySeverity : left.rule().compareTo(right.rule());
            }
        });
        List<Map<String, Object>> list = new ArrayList<Map<String, Object>>(sorted.size());
        for (ActiveAlert alert : sorted) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("rule", alert.rule());
            item.put("severity", alert.severity());
            item.put("message", alert.message());
            item.put("value", alert.value());
            item.put("threshold", alert.threshold());
            item.put("since", alert.since);
            list.add(Collections.unmodifiableMap(item));
        }
        return Collections.unmodifiableList(list);
    }

    private static int severityRank(String severity) {
        return AlertCandidate.SEVERITY_CRITICAL.equals(severity) ? 0 : 1;
    }

    /** 生效中的告警：候选内容 + 首次触发时间（持续满足时保持不变） */
    private static final class ActiveAlert {
        private final AlertCandidate candidate;
        private final long since;

        private ActiveAlert(AlertCandidate candidate, long since) {
            this.candidate = candidate;
            this.since = since;
        }

        private String rule() {
            return candidate.rule;
        }

        private String severity() {
            return candidate.severity;
        }

        private String message() {
            return candidate.message;
        }

        private Number value() {
            return candidate.value;
        }

        private Number threshold() {
            return candidate.threshold;
        }
    }
}
