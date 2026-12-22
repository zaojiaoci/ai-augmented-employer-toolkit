package io.github.aiaugmentedemployertoolkit.service.pipeline;

import io.github.aiaugmentedemployertoolkit.dto.AnalyzeResponse;
import io.github.aiaugmentedemployertoolkit.dto.DataGuard;
import io.github.aiaugmentedemployertoolkit.dto.TransitionPath;
import io.github.aiaugmentedemployertoolkit.service.IllustrativeDataGuard;
import io.github.aiaugmentedemployertoolkit.service.KnowledgeBaseService;
import io.github.aiaugmentedemployertoolkit.service.StanceGuard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * 输出层护栏。
 * <p>
 * 两件事：
 * 1. 示意数据硬护栏——脱敏从 {@code illustrative} 片段里学到的数值；
 * 2. 立场护栏——检测「被替代 / 裁员」式立场失当表述。
 * <p>
 * 知识库尚未加载完成时护栏为空，此时原样返回，不阻塞主链路。
 */
public final class OutputGuard {

    private static final Logger log = LoggerFactory.getLogger(OutputGuard.class);

    private final KnowledgeBaseService knowledgeBase;
    private final StanceGuard stanceGuard;

    public OutputGuard(KnowledgeBaseService knowledgeBase, StanceGuard stanceGuard) {
        this.knowledgeBase = knowledgeBase;
        this.stanceGuard = stanceGuard == null ? new StanceGuard() : stanceGuard;
    }

    /**
     * 对一段流式可见文本做示意数据脱敏，不影响打字机效果。
     */
    public String sanitize(String text) {
        IllustrativeDataGuard guard = knowledgeBase == null ? null : knowledgeBase.getGuard();
        if (guard == null || text == null) {
            return text == null ? "" : text;
        }
        return guard.check(text).sanitized();
    }

    /**
     * 对解析后的结构化结果施加两道护栏，并写入 {@link DataGuard} 检测结果：
     * 1. 示意数据硬护栏——脱敏 summary / skillGap / encouragement；
     * 2. 立场护栏——检测转岗建议是否出现立场失当表述。
     */
    public void apply(AnalyzeResponse response) {
        if (response == null) {
            return;
        }
        IllustrativeDataGuard ig = knowledgeBase == null ? null : knowledgeBase.getGuard();
        boolean leak = false;
        List<String> leaked = new ArrayList<>();

        if (ig != null) {
            if (response.getSummary() != null) {
                IllustrativeDataGuard.Result r = ig.check(response.getSummary());
                if (r.leakDetected()) {
                    leak = true;
                    leaked.addAll(r.leakedFragments());
                    response.setSummary(r.sanitized());
                }
            }
            TransitionPath tp = response.getTransitionPath();
            if (tp != null) {
                if (tp.getSkillGap() != null) {
                    IllustrativeDataGuard.Result r = ig.check(tp.getSkillGap());
                    if (r.leakDetected()) {
                        leak = true;
                        leaked.addAll(r.leakedFragments());
                        tp.setSkillGap(r.sanitized());
                    }
                }
                if (tp.getEncouragement() != null) {
                    IllustrativeDataGuard.Result r = ig.check(tp.getEncouragement());
                    if (r.leakDetected()) {
                        leak = true;
                        leaked.addAll(r.leakedFragments());
                        tp.setEncouragement(r.sanitized());
                    }
                }
                // suggestedRole / transferableSkills 是岗位名称或能力名，不含示意数值，跳过
            }
        }

        StringBuilder stanceText = new StringBuilder();
        if (response.getSummary() != null) {
            stanceText.append(response.getSummary()).append("\n");
        }
        TransitionPath tp = response.getTransitionPath();
        if (tp != null) {
            if (tp.getSuggestedRole() != null) stanceText.append(tp.getSuggestedRole()).append("\n");
            if (tp.getSkillGap() != null) stanceText.append(tp.getSkillGap()).append("\n");
            if (tp.getEncouragement() != null) stanceText.append(tp.getEncouragement());
        }
        List<String> stance = stanceGuard.matchedPhrases(stanceText.toString());
        boolean stanceHit = !stance.isEmpty();
        if (stanceHit) {
            log.warn("立场护栏触发：转岗建议出现替代/裁员式表述 {}", stance);
        }
        if (leak) {
            log.warn("示意数据硬护栏触发：输出泄露 illustrative 数值 {}，已脱敏", leaked);
        }

        response.setDataGuard(new DataGuard(leak, leaked, stanceHit, stance));
    }

    /**
     * 流式正文已经下发，无法回改，只能检测并告警。
     */
    public void warnIfReplacementFraming(String visibleText) {
        if (stanceGuard.detectsReplacementFraming(visibleText)) {
            log.warn("立场护栏触发（流式正文）：输出出现替代/裁员式表述 {}",
                    stanceGuard.matchedPhrases(visibleText));
        }
    }
}
