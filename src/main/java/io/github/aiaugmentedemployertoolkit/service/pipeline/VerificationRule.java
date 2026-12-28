package io.github.aiaugmentedemployertoolkit.service.pipeline;

import io.github.aiaugmentedemployertoolkit.dto.AnalyzeResponse;

import java.util.List;

/**
 * 一条确定性校验规则。
 * <p>
 * 规则只负责把发现的问题追加到列表，不短路、不做修复决策；
 * 这样一次校验可以收集全部问题，而不是只回喂第一条。
 */
@FunctionalInterface
public interface VerificationRule {

    void check(AnalyzeResponse response, List<VerificationIssue> issues);
}
